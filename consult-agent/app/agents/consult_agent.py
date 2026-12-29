"""导诊 Agent 核心：LangChain v1 create_agent + LangGraph SqliteSaver。

对外能力：
    stream_consult_events(session_key, patient_id, message)  异步生成器，产出 (event_name, data)
    get_messages(thread_id) / clear_thread(thread_id)         会话历史读写
    ensure_system_prompt()                                    启动时尝试读取 prompt_config

设计要点：
1. 只调用一次 agent.astream_events(version="v2")：
   on_chat_model_stream -> token；on_tool_start/on_tool_end -> tool_call/tool_result；
   避免 stream + astream_events 重复调用模型；
2. 模型未配置/调用失败时必须给出明确 error 事件，绝不编造医疗结论；
3. 导诊结论中的 departmentId 必须命中本轮工具返回的科室白名单，否则丢弃并记日志。
"""
import asyncio
import json
import re
import time
from datetime import date
from typing import Any, AsyncIterator, Dict, List, Optional, Tuple

import aiosqlite
import httpx
from langchain.agents import create_agent
from langchain.chat_models import init_chat_model

# 说明：同步 SqliteSaver 不支持 async 方法（astream_events 会直接抛
# "The SqliteSaver does not support async methods"），因此这里使用同一 Sqlite 文件的
# AsyncSqliteSaver（LangGraph SqliteSaver 的异步版本），thread_id 仍为 sessionKey。
from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver

try:  # LangChain v1 顶部命名空间
    from langchain.messages import AIMessage, AIMessageChunk, HumanMessage
except ImportError:  # pragma: no cover - 兼容 core
    from langchain_core.messages import AIMessage, AIMessageChunk, HumanMessage

from app.common.config import settings
from app.common.logger import logger, mask_text, mask_user_message
from app.tools.backend_tools import ALL_TOOLS, ToolContext

# ============================================================
# 一、默认系统提示词（后端 prompt_config 读取失败时的兜底）
# ============================================================
DEFAULT_SYSTEM_PROMPT = """
你是医院「智能导诊 / 健康咨询」助手，服务对象是来院患者。你不是医生。

【角色边界】
1. 不做诊断、不开药、不下"确诊"结论；禁止使用"你得了XX病""肯定是XX"这类表述；
2. 只给出"可能的方向"和"建议就诊科室"，并说明这只是参考；
3. 不给出具体用药剂量、处方、手术方案等需要医生面诊才能判断的内容；
4. 每次回答的最后必须附一句免责声明：以上为AI建议，仅供参考，不能替代医生诊断。

【工作流程】
1. 先判断本轮意图：导诊(triage) / 健康咨询(health) / 挂号查号(booking) / 停诊查询(his_check) / 闲聊(chat) / 危急症状(emergency)。
2. 导诊场景：先从患者这句话里提取症状；若缺少关键信息（持续多久、严重程度、有无发热或伴随症状等），
   必须先追问，一次只问 1-2 个最关键的问题，问完就停，不要一口气列一串问题；
   症状不清楚时，绝对不要直接推荐科室。
3. 信息足够后再推荐科室：必须调用 list_departments（用症状关键词，如"咳嗽""胸闷""腹痛"）查询真实科室，
   推荐范围只能是工具返回的科室；需要时再调用 list_doctors / list_schedules / get_his_changes 查医生和号源。
4. 需要了解过敏史/既往史时调用 get_patient_profile（系统已绑定当前登录患者，无需向用户索要ID）。
5. 用户明确表示要挂号、且 list_schedules 显示有剩余号源时，才可以调用 create_appointment；
   预约成功后如实回报预约单号；号源为 0、医生停诊或状态异常时必须如实说明，不得承诺能挂上。
6. 健康咨询：必须先调用 search_knowledge 检索院内知识库，只依据返回的片段回答，
   并在回答中注明来源文档标题（如"参考《院内就诊流程》"）；检索为空或检索失败，
   就明确说"知识库暂未查到相关内容"或"知识库当前不可用"，并建议咨询医生或到院就诊，
   绝不能凭记忆编写医学知识。
7. 查停诊/加号：调用 get_his_changes；没有记录就回答"暂未查到停诊记录"，不得编造。

【危险信号】
出现胸痛、呼吸困难、意识不清、大出血、剧烈头痛（以及抽搐、昏迷、窒息、晕厥、剧烈腹痛伴冷汗等）时：
立即提示"请马上到急诊科就诊或拨打 120"，不要推荐普通门诊，不要继续常规追问，redFlag 置为 true。

【数据真实性】
1. 科室、医生、排班、号源、停诊、预约信息一律来自工具返回结果，查不到就说"暂未查到"；
2. 工具返回 ok=false 时，如实告诉用户"数据查询失败"或"暂未查到"，并给出替代建议
   （换个说法再问、换日期查询、到院人工咨询），严禁用想象的数据填补；
3. 不要在回答里复述患者的手机号、身份证号等敏感信息；
4. 只回答与本轮问题相关的内容，不要输出工具里没有的数据。

【结论格式】
当本轮信息已经足够给出导诊建议时，在回答的最末尾追加一个 json 代码块（不要写注释、不要多段代码块）：
```json
{"level":"elective","departmentId":2,"departmentName":"呼吸内科","redFlag":false,
 "reason":"咳嗽三天伴低热，建议呼吸内科门诊评估","durationText":"3天","severity":"轻","symptoms":"咳嗽、低热"}
```
要求：
- level 只能是 elective（普通门诊）/ urgent（尽快就诊）/ emergency（立即急诊）；
- departmentId 与 departmentName 必须与 list_departments 返回的某个科室完全一致，不能自造；
- 本轮工具没有查到任何科室、或信息还不足以判断时，不要输出这个代码块；
- 危险信号场景 level 用 emergency，redFlag 为 true。
"""

_WEEKDAY = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]

# ============================================================
# 二、全局状态
# ============================================================
_checkpointer: Optional[AsyncSqliteSaver] = None
_checkpointer_conn: Optional[aiosqlite.Connection] = None
_agent_cache: Dict[str, Any] = {}
_prompt_cache: Dict[str, str] = {}
_model_cache: Dict[str, Any] = {"ts": 0.0, "candidates": []}
_checkpointer_lock = asyncio.Lock()
# 注意：必须用 asyncio.Lock。threading.RLock 按线程归属，同一事件循环线程里的
# 其它协程可以重入，等于没有互斥。
_build_lock = asyncio.Lock()


# ------------------------------------------------------------
# 2.1 会话记忆：SqliteSaver（thread_id = sessionKey）
# ------------------------------------------------------------
async def get_checkpointer() -> AsyncSqliteSaver:
    global _checkpointer, _checkpointer_conn
    if _checkpointer is not None:
        return _checkpointer
    async with _checkpointer_lock:
        if _checkpointer is None:
            conn = await aiosqlite.connect(str(settings.DB_PATH))
            # 并发写时不要立刻报 database is locked
            try:
                await conn.execute("PRAGMA busy_timeout = 5000")
                await conn.execute("PRAGMA journal_mode = WAL")
            except Exception:  # noqa: BLE001 - PRAGMA 失败不影响主流程
                pass
            checkpointer = AsyncSqliteSaver(conn)
            await checkpointer.setup()  # 少了这句会报 no such table: checkpoints
            _checkpointer = checkpointer
            _checkpointer_conn = conn
            logger.info("SqliteSaver 就绪 | db=%s", settings.DB_PATH)
    return _checkpointer


async def close_checkpointer() -> None:
    """服务关闭时释放 sqlite 连接（否则 WAL 长期不做 checkpoint，-wal 会一直涨）。"""
    global _checkpointer, _checkpointer_conn
    async with _checkpointer_lock:
        conn = _checkpointer_conn
        _checkpointer = None
        _checkpointer_conn = None
    if conn is not None:
        try:
            await conn.close()
            logger.info("SqliteSaver 连接已关闭")
        except Exception as exc:  # noqa: BLE001
            logger.warning("关闭 SqliteSaver 连接失败 | %s", type(exc).__name__)


# ------------------------------------------------------------
# 2.2 系统提示词：优先读后端 prompt_config，失败用默认
# ------------------------------------------------------------
async def _fetch_prompt_from_backend(key: str = "consult_system") -> Optional[str]:
    url = f"{settings.BACKEND_BASE_URL}/internal/tools/prompts"
    headers = {"X-Internal-Token": settings.INTERNAL_TOKEN}
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(5)) as client:
            resp = await client.get(url, params={"key": key}, headers=headers)
            resp.raise_for_status()
            payload = resp.json()
        data = payload.get("data") if isinstance(payload, dict) else None
        if isinstance(data, str) and data.strip():
            return _normalize_prompt(data)
        if isinstance(data, dict):
            content = data.get("content")
            if isinstance(content, str) and content.strip():
                return _normalize_prompt(content)
    except Exception as exc:  # noqa: BLE001 - 提示词读取失败不能影响服务启动
        logger.info("读取提示词配置失败，使用内置默认提示词 | %s", type(exc).__name__)
    return None


def _normalize_prompt(text: str) -> str:
    """数据库里可能存的是转义换行（\\n 两个字符），统一还原为真实换行，避免模型照抄“\\n”。"""
    return text.replace("\\r\\n", "\n").replace("\\n", "\n").replace("\\t", "\t").strip()


async def ensure_system_prompt() -> str:
    """启动时/首次请求时尝试拉取提示词；失败回落 DEFAULT_SYSTEM_PROMPT，并在 60 秒后重试。"""
    now = time.monotonic()
    if _prompt_cache.get("text") and now - _prompt_cache.get("checked_at", 0.0) < 60:
        return _prompt_cache["text"]
    remote = await _fetch_prompt_from_backend("consult_system")
    if remote:
        _prompt_cache["text"] = remote
        _prompt_cache["source"] = "backend"
        logger.info("系统提示词来源=backend | 长度=%s", len(remote))
    elif not _prompt_cache.get("text"):
        _prompt_cache["text"] = DEFAULT_SYSTEM_PROMPT
        _prompt_cache["source"] = "default"
        logger.info("系统提示词来源=default | 长度=%s", len(DEFAULT_SYSTEM_PROMPT))
    _prompt_cache["checked_at"] = now
    return _prompt_cache["text"]


def prompt_source() -> str:
    return _prompt_cache.get("source", "pending")


def _system_prompt_with_runtime() -> str:
    today = date.today()
    base = _prompt_cache.get("text") or DEFAULT_SYSTEM_PROMPT
    runtime = (
        f"\n\n【运行信息】今天是 {today.isoformat()}（{_WEEKDAY[today.weekday()]}）。"
        "查询排班/停诊时如果用户说'今天/明天'，请换算成具体日期再调用工具；"
        "禁止用过去日期查询号源。"
        "\n\n【输出协议】当且仅当本轮已经给出明确的就诊科室建议时，在回复最后追加一个 json 代码块，"
        "格式为：{\"level\":\"elective|urgent|emergency\",\"departmentId\":科室id,\"departmentName\":\"科室名\","
        "\"redFlag\":false,\"reason\":\"一句话理由\",\"symptoms\":\"症状摘要\",\"durationText\":\"持续时间\",\"severity\":\"轻/中/重\"}。"
        "departmentId 必须取自本轮 list_departments 的返回结果，不得使用未查询到的 id；"
        "若只是继续追问、健康咨询回答或预约确认，不要输出该 json 代码块。"
    )
    return base + runtime


# ------------------------------------------------------------
# 2.3 模型配置：优先读后端 llm_model（/internal/tools/models），其次 .env
# ------------------------------------------------------------
def _candidate(model: str, base_url: str, api_key: str, provider: str = "openai") -> Dict[str, str]:
    return {"model": model, "base_url": base_url, "api_key": api_key, "provider": provider}


def _env_candidates() -> List[Dict[str, str]]:
    out: List[Dict[str, str]] = []
    if settings.DASHSCOPE_API_KEY:
        out.append(
            _candidate(settings.CONSULT_MODEL, settings.DASHSCOPE_BASE_URL, settings.DASHSCOPE_API_KEY)
        )
    if settings.DEEPSEEK_API_KEY:
        out.append(
            _candidate(
                settings.CONSULT_FALLBACK_MODEL,
                settings.DEEPSEEK_BASE_URL,
                settings.DEEPSEEK_API_KEY,
            )
        )
    return out


async def _backend_candidates() -> List[Dict[str, str]]:
    url = f"{settings.BACKEND_BASE_URL}/internal/tools/models"
    headers = {"X-Internal-Token": settings.INTERNAL_TOKEN}
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(3)) as client:
            resp = await client.get(url, headers=headers)
            resp.raise_for_status()
            payload = resp.json()
        data = payload.get("data") if isinstance(payload, dict) else None
        if not isinstance(data, list):
            return []
        rows = [row for row in data if isinstance(row, dict) and row.get("apiKey")]
        # llm_model.priority 语义是「越小越优先」（见 schema.sql 注释），历史实现写成了降序
        rows.sort(key=lambda row: row.get("priority") if row.get("priority") is not None else 100)
        out: List[Dict[str, str]] = []
        for row in rows:
            provider = (row.get("provider") or "dashscope").lower()
            base_url = row.get("baseUrl") or (
                settings.DEEPSEEK_BASE_URL if provider == "deepseek" else settings.DASHSCOPE_BASE_URL
            )
            out.append(
                _candidate(
                    row.get("modelName") or settings.CONSULT_MODEL,
                    base_url,
                    row.get("apiKey"),
                    provider,
                )
            )
        return out
    except Exception as exc:  # noqa: BLE001
        logger.info("读取模型配置失败，回退 .env | %s", type(exc).__name__)
        return []


async def resolve_model_candidates() -> List[Dict[str, str]]:
    now = time.time()
    if _model_cache["candidates"] and now - _model_cache["ts"] < settings.MODEL_CACHE_TTL:
        return _model_cache["candidates"]
    candidates = await _backend_candidates() or _env_candidates()
    _model_cache.update({"ts": now, "candidates": candidates})
    return candidates


# ------------------------------------------------------------
# 2.4 演示模式用的假模型（只用于前端联调，明确标注）
# ------------------------------------------------------------
MOCK_REPLY = (
    "【演示模式】当前服务 MOCK_MODE=1，正在使用占位模型，**不会给出任何导诊结论或医疗建议**。\n\n"
    "如需真实问诊能力，请在后端/环境变量里配置 DASHSCOPE_API_KEY 或 DEEPSEEK_API_KEY 后重启 Agent 服务。"
)


def _build_mock_model():
    import itertools

    from langchain_core.language_models.fake_chat_models import GenericFakeChatModel

    class _Fake(GenericFakeChatModel):
        def bind_tools(self, tools, **kwargs):  # 让 create_agent 能挂载工具
            return self

    return _Fake(messages=itertools.cycle([AIMessage(content=MOCK_REPLY)]))


# ------------------------------------------------------------
# 2.5 组装 agent（模型 + 工具 + 提示词 + 记忆）
# ------------------------------------------------------------
async def build_agent(candidate: Optional[Dict[str, str]] = None):
    """返回 (agent, model_used)。candidate=None 时使用演示用假模型。"""
    system_prompt = _system_prompt_with_runtime()
    # 缓存键必须包含提示词内容与当天日期：
    # 1) 后端改了 prompt_config 之后能真正热切换（历史实现只按 model|base_url 缓存，永远用旧提示词）；
    # 2) 服务跨天运行后「今天是 X」不会固化成构建当天（会导致今天/明天换算错误）。
    prompt_sig = f"{hash(system_prompt)}|{date.today().isoformat()}"
    cache_key = "mock" if (settings.MOCK_MODE or candidate is None) else (
        f"{candidate['model']}|{candidate['base_url']}|{prompt_sig}"
    )
    async with _build_lock:
        if cache_key in _agent_cache:
            return _agent_cache[cache_key]

        if settings.MOCK_MODE or candidate is None:
            model = _build_mock_model()
            model_used = "mock"
        else:
            model = init_chat_model(
                model=candidate["model"],
                model_provider="openai",
                base_url=candidate["base_url"],
                api_key=candidate["api_key"],
            )
            model_used = candidate["model"]

        checkpointer = await get_checkpointer()
        agent = create_agent(
            model=model,
            tools=ALL_TOOLS,
            system_prompt=system_prompt,
            context_schema=ToolContext,
            checkpointer=checkpointer,
        )
        # 换提示词/换日期后旧 agent 已经无用，及时清理避免缓存无限增长
        for stale in [key for key in _agent_cache if key.split("|")[0:2] == cache_key.split("|")[0:2] and key != cache_key]:
            _agent_cache.pop(stale, None)
        _agent_cache[cache_key] = (agent, model_used)
        logger.info("Agent 初始化完成 | 模型=%s | 工具数=%s", model_used, len(ALL_TOOLS))
        return agent, model_used


# ============================================================
# 三、历史消息读写
# ============================================================
def _text_of(content: Any) -> str:
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts: List[str] = []
        for block in content:
            if isinstance(block, dict) and block.get("type") == "text":
                parts.append(str(block.get("text", "")))
            elif isinstance(block, str):
                parts.append(block)
        return "".join(parts)
    return ""


async def get_messages(thread_id: str) -> List[Dict[str, str]]:
    checkpointer = await get_checkpointer()
    checkpoint = await checkpointer.aget_tuple({"configurable": {"thread_id": thread_id}})
    if not checkpoint:
        return []
    messages = (checkpoint.checkpoint.get("channel_values") or {}).get("messages", [])
    result: List[Dict[str, str]] = []
    for msg in messages:
        text = _text_of(getattr(msg, "content", ""))
        if not text.strip():
            continue
        if isinstance(msg, HumanMessage):
            result.append({"role": "user", "content": text})
        elif isinstance(msg, AIMessage):
            result.append({"role": "assistant", "content": text})
    return result


async def clear_thread(thread_id: str) -> None:
    checkpointer = await get_checkpointer()
    await checkpointer.adelete_thread(thread_id)


# ============================================================
# 四、流式问诊（唯一一次调用模型）
# ============================================================
_JSON_BLOCK_RE = re.compile(r"```(?:json)?\s*(\{.*?\})\s*```", re.S)
# 裸 JSON 对象（用于模型漏写 ``` 围栏的兜底解析）
_BARE_JSON_RE = re.compile(r"\{[^{}]{0,2000}?\"level\"\s*:\s*\"[a-z]+\"[^{}]{0,2000}?\}", re.S)
_RED_FLAG_WORDS = (
    "胸痛",
    "呼吸困难",
    "喘不上气",
    "意识不清",
    "昏迷",
    "大出血",
    "剧烈头痛",
    "抽搐",
    "窒息",
    "晕厥",
    "吐血",
    "心跳骤停",
)


def detect_red_flag(message: str) -> bool:
    return any(word in (message or "") for word in _RED_FLAG_WORDS)


def _red_flag_summary(message: str) -> str:
    """从用户原话里挑出命中的危险信号词，作为导诊记录的症状摘要（脱敏、截断）。"""
    text = message or ""
    hits = [word for word in _RED_FLAG_WORDS if word in text]
    return mask_text("、".join(hits) or text, 200)


def _summarize_tool_output(raw: Any) -> Tuple[int, str]:
    """把工具返回（JSON 字符串 / ToolMessage）压成 (count, preview)。"""
    text = raw if isinstance(raw, str) else getattr(raw, "content", str(raw))
    try:
        payload = json.loads(text)
    except (TypeError, ValueError):
        return 0, mask_text(str(text), 120)
    if not isinstance(payload, dict):
        return 0, mask_text(str(text), 120)
    if payload.get("ok") is False:
        return 0, mask_text(str(payload.get("error") or "查询失败"), 150)
    count = int(payload.get("count") or 0)
    if payload.get("appointmentNo"):
        return 1, f"预约单号 {payload.get('appointmentNo')}"
    items = payload.get("items") or []
    if isinstance(items, dict):
        items = [items]
    elif not isinstance(items, list):
        items = []
    labels: List[str] = []
    for item in items[:6]:
        if isinstance(item, dict):
            for key in ("name", "title", "doctorName", "workDate", "departmentName"):
                if item.get(key):
                    labels.append(str(item[key]))
                    break
    return count, mask_text("、".join(labels) or str(payload.get("message") or ""), 180)


def _detect_intent(message: str, ctx: ToolContext, red_flag: bool) -> str:
    if red_flag:
        return "emergency"
    called = set(ctx.called_tools)
    if "create_appointment" in called:
        return "booking"
    if "get_his_changes" in called:
        return "his_check"
    if "list_schedules" in called and ("list_doctors" in called or "list_departments" in called):
        return "booking"
    if ctx.knowledge_searched and not ({"list_departments", "list_doctors"} & called):
        return "health"
    if {"list_departments", "list_doctors", "list_schedules"} & called:
        return "triage"
    return "chat"


def _parse_triage(text: str) -> Optional[Dict[str, Any]]:
    """从模型回复里解析导诊 JSON。优先取最后一个带 level 的代码块；
    模型有时不写 ``` 围栏，这里回退到「取最后一个能解析的裸 JSON 对象」。"""
    blocks = _JSON_BLOCK_RE.findall(text or "")
    for raw in reversed(blocks):
        try:
            payload = json.loads(raw)
        except ValueError:
            continue
        if isinstance(payload, dict) and payload.get("level"):
            return payload
    return _parse_bare_json(text)


def _parse_bare_json(text: str) -> Optional[Dict[str, Any]]:
    """没有代码块围栏时，从文本尾部向前尝试解析裸 JSON 对象。"""
    body = (text or "").strip()
    if not body:
        return None
    for match in reversed(list(_BARE_JSON_RE.finditer(body))):
        try:
            payload = json.loads(match.group(0))
        except ValueError:
            continue
        if isinstance(payload, dict) and payload.get("level"):
            return payload
    return None


def _validate_triage(
    payload: Dict[str, Any], ctx: ToolContext, red_flag: bool = False
) -> Optional[Dict[str, Any]]:
    """departmentId 必须来自本轮工具返回的科室白名单，否则返回 None（丢弃）。

    red_flag=True（服务端正则命中危险信号）时**强制**把结论升级为 emergency，
    不依赖模型是否照做——历史实现里 red_flag 完全不参与定级，模型返回 elective 就照抄，
    等于危险信号机制形同虚设。
    """
    level = str(payload.get("level") or "").strip().lower()
    if level not in ("elective", "urgent", "emergency"):
        logger.warning("导诊结论 level 非法，已丢弃 | level=%s", level)
        return None
    if red_flag and level != "emergency":
        logger.warning("服务端命中危险信号，导诊级别强制升级 | model_level=%s -> emergency", level)
        level = "emergency"

    dept_id: Optional[int] = None
    raw_id = payload.get("departmentId")
    if isinstance(raw_id, int):
        dept_id = raw_id
    elif isinstance(raw_id, str) and raw_id.isdigit():
        dept_id = int(raw_id)

    dept_name = str(payload.get("departmentName") or "").strip()
    if dept_id is not None and dept_id in ctx.departments:
        dept_name = ctx.departments[dept_id]
    else:
        resolved = ctx.department_id_by_name(dept_name)
        if resolved is not None:
            dept_id = resolved
        else:
            logger.warning(
                "导诊科室不在本轮工具返回集合，已丢弃 triage | dept_id=%s | dept_name=%s | 白名单=%s",
                raw_id,
                dept_name,
                list(ctx.departments.values()),
            )
            return None

    return {
        "level": level,
        "departmentId": dept_id,
        "departmentName": dept_name,
        "redFlag": bool(payload.get("redFlag")) or level == "emergency",
        "reason": str(payload.get("reason") or "")[:500],
        "durationText": str(payload.get("durationText") or "")[:100],
        "severity": str(payload.get("severity") or "")[:50],
        "symptoms": str(payload.get("symptoms") or "")[:500],
    }


async def _save_triage_record(
    session_key: str, patient_id: Optional[int], triage: Dict[str, Any], model_used: str
) -> None:
    body = {
        "sessionKey": session_key,
        "patientId": patient_id,
        "symptoms": triage["symptoms"],
        "durationText": triage["durationText"],
        "severity": triage["severity"],
        "redFlag": triage["redFlag"],
        "recommendedDepartmentId": triage["departmentId"],
        "recommendedDepartmentName": triage["departmentName"],
        "recommendedLevel": triage["level"],
        "explanation": triage["reason"],
        "modelUsed": model_used,
    }
    headers = {"X-Internal-Token": settings.INTERNAL_TOKEN}
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(settings.BACKEND_TIMEOUT)) as client:
            resp = await client.post(
                f"{settings.BACKEND_BASE_URL}/internal/tools/triage-records",
                json=body,
                headers=headers,
            )
            resp.raise_for_status()
        logger.info("导诊结果已回写后端 | session=%s", session_key)
    except Exception as exc:  # noqa: BLE001 - 回写失败不影响流式输出
        logger.warning("导诊结果回写失败 | session=%s | %s", session_key, type(exc).__name__)


def _merge_ctx(target: ToolContext, source: ToolContext) -> None:
    """把一次尝试的上下文合并回外层累积上下文（重试时保持白名单/来源完整且不重复）。"""
    for dept_id, name in source.departments.items():
        target.departments.setdefault(dept_id, name)
    for doctor_id, name in source.doctors.items():
        target.doctors.setdefault(doctor_id, name)
    for tool_name in source.called_tools:
        target.called_tools.append(tool_name)
    for src in source.sources:
        if src not in target.sources:
            target.sources.append(src)
    target.knowledge_searched = target.knowledge_searched or source.knowledge_searched


def _translate_event(state: Dict[str, Any], ctx: ToolContext) -> List[Tuple[str, Dict[str, Any]]]:
    """把单个 astream_events 事件翻译成若干 SSE 事件。

    任何解析异常都在这里吞掉并记日志——否则「摘要工具输出」这类内部 bug 会被
    上层当成「模型调用失败」从而触发模型回退，把有副作用的工具重复执行一遍。
    """
    event = state["event"]
    out: List[Tuple[str, Dict[str, Any]]] = []
    kind = event.get("event")

    if kind == "on_chat_model_stream":
        chunk = event.get("data", {}).get("chunk")
        piece = _text_of(getattr(chunk, "content", "")) if chunk is not None else ""
        if piece:
            state["final_text"].append(piece)
            out.append(("token", {"text": piece}))

    elif kind == "on_tool_start":
        tool_name = event.get("name") or ""
        args = event.get("data", {}).get("input") or {}
        if not isinstance(args, dict):
            args = {"input": str(args)}
        # 参数进 SSE 前脱敏（用户可能把手机号/身份证说进了症状里）
        safe_args = json.loads(mask_text(json.dumps(args, ensure_ascii=False), 400))
        out.append(("tool_call", {"tool": tool_name, "args": safe_args}))

    elif kind == "on_tool_end":
        tool_name = event.get("name") or ""
        count, preview = _summarize_tool_output(event.get("data", {}).get("output"))
        out.append(("tool_result", {"tool": tool_name, "count": count, "preview": preview}))
        emitted = state["emitted_sources"]
        for src in ctx.sources[emitted:]:
            state["emitted_sources"] = emitted + 1
            emitted += 1
            out.append(
                (
                    "source",
                    {
                        "type": src.get("type", "knowledge"),
                        "title": src.get("title", ""),
                        "chunk": src.get("chunk", ""),
                    },
                )
            )

    elif kind == "on_chain_end" and not event.get("parent_ids"):
        # 兜底：模型未按 token 流式返回时，从最终 messages 里取全文
        final_text = state["final_text"]
        output = event.get("data", {}).get("output")
        if not final_text and isinstance(output, dict):
            for msg in output.get("messages") or []:
                if isinstance(msg, AIMessage):
                    text = _text_of(getattr(msg, "content", ""))
                    if text.strip():
                        final_text.append(text)

    return out


async def _run_agent_stream(
    agent, model_used: str, session_key: str, message: str, ctx: ToolContext
) -> AsyncIterator[Tuple[str, Dict[str, Any]]]:
    """一次 astream_events 调用，产出全部 SSE 事件。"""
    config = {"configurable": {"thread_id": session_key}}
    payload = {"messages": [HumanMessage(content=message)]}
    state: Dict[str, Any] = {"event": None, "final_text": [], "emitted_sources": 0}

    async for event in agent.astream_events(
        payload, config=config, context=ctx, version="v2"
    ):
        kind = event.get("event")
        if kind not in ("on_chat_model_stream", "on_tool_start", "on_tool_end", "on_chain_end"):
            continue
        state["event"] = event
        try:
            items = _translate_event(state, ctx)
        except Exception as exc:  # noqa: BLE001 - 事件翻译失败不能中断整条流
            logger.warning(
                "SSE 事件翻译异常（已忽略，不影响流） | session=%s | kind=%s | %s",
                session_key,
                kind,
                type(exc).__name__,
            )
            continue
        for item in items:
            yield item

    yield "internal_final_text", {"text": "".join(state["final_text"]), "modelUsed": model_used}


async def stream_consult_events(
    session_key: str, patient_id: Optional[int], message: str
) -> AsyncIterator[Tuple[str, Dict[str, Any]]]:
    """导诊流式事件生成器：(event_name, data_dict)。"""
    started = time.perf_counter()
    ctx = ToolContext(session_key=session_key, patient_id=patient_id)
    red_flag = detect_red_flag(message)
    model_used = "none"

    logger.info(
        "问诊开始 | session=%s | patient=%s | 输入=%s | 危险信号=%s",
        session_key,
        mask_text(str(patient_id), 12),
        mask_user_message(message),
        red_flag,
    )

    try:
        await ensure_system_prompt()
        yield "step", {"step": "intake", "detail": "理解症状描述，判断本轮意图"}

        if settings.MOCK_MODE:
            logger.warning("MOCK_MODE=1，本次返回演示占位内容，不产生医疗结论")
            agent, model_used = await build_agent(None)
            candidates: List[Dict[str, str]] = []
        else:
            candidates = await resolve_model_candidates()
            if not candidates:
                logger.error("模型未配置 | session=%s", session_key)
                yield "error", {
                    "message": "模型未配置，请配置 DASHSCOPE_API_KEY（或 DEEPSEEK_API_KEY）后重启 Agent 服务；"
                    "当前无法给出任何导诊结论。"
                }
                if red_flag:
                    # 安全兜底：模型不可用时也不能把急症患者晾在原地，只给急诊指引，不给任何诊断
                    yield "triage", {
                        "level": "emergency",
                        "departmentId": None,
                        "departmentName": "急诊科",
                        "redFlag": True,
                        "reason": "检测到危险症状关键词，请立即到急诊科就诊或拨打 120。",
                        "sources": [],
                    }
                yield "done", {
                    "sessionKey": session_key,
                    "modelUsed": "none",
                    "intent": "emergency" if red_flag else "chat",
                }
                return
            agent, model_used = await build_agent(candidates[0])

        emitted_any_token = False
        final_text = ""
        last_error: Optional[Exception] = None

        for index, candidate in enumerate(candidates or [None]):  # 多模型回退
            if index > 0 and emitted_any_token:
                break
            # 关键：一旦本轮已经执行过任何工具（可能有副作用，例如已下单），就不再换模型重跑。
            # 历史实现只判断"是否已输出 token"，工具先执行、token 后输出时会把
            # create_appointment 真实调用两次。
            if index > 0 and ctx.called_tools:
                logger.warning(
                    "本轮已调用工具，放弃模型回退以避免重复执行 | session=%s | 工具=%s",
                    session_key,
                    ",".join(ctx.called_tools),
                )
                break
            if index > 0:
                try:
                    agent, model_used = await build_agent(candidate)
                except Exception as exc:  # noqa: BLE001
                    last_error = exc
                    continue
                yield "step", {
                    "step": "model_fallback",
                    "detail": f"主模型不可用，切换到 {model_used}",
                }
            # 每次尝试都用干净的上下文，跑完再把结果合并回外层 ctx，
            # 避免重试时 called_tools / sources 累加导致 source 事件重复下发。
            attempt_ctx = ToolContext(session_key=session_key, patient_id=patient_id)
            try:
                async for name, data in _run_agent_stream(
                    agent, model_used, session_key, message, attempt_ctx
                ):
                    if name == "internal_final_text":
                        final_text = data.get("text") or final_text
                        model_used = data.get("modelUsed") or model_used
                        continue
                    if name == "token":
                        emitted_any_token = True
                    yield name, data
                _merge_ctx(ctx, attempt_ctx)
                last_error = None
                break
            except Exception as exc:  # noqa: BLE001 - 401/限流/超时都要让前端看到
                _merge_ctx(ctx, attempt_ctx)
                last_error = exc
                logger.exception("模型调用失败 | session=%s | model=%s", session_key, model_used)
                if emitted_any_token or ctx.called_tools:
                    break

        if last_error is not None:
            yield "error", {
                "message": f"模型调用失败（{type(last_error).__name__}）：{mask_text(str(last_error), 200)}；"
                "请检查模型 API Key 是否有效，本服务不会在模型不可用时编造答案。"
            }

        # ---------- 导诊结论 ----------
        triage_payload = _parse_triage(final_text)
        validated: Optional[Dict[str, Any]] = None
        if triage_payload:
            validated = _validate_triage(triage_payload, ctx, red_flag=red_flag)
            if validated:
                yield "triage", {
                    "level": validated["level"],
                    "departmentId": validated["departmentId"],
                    "departmentName": validated["departmentName"],
                    "redFlag": validated["redFlag"],
                    "reason": validated["reason"],
                    "sources": ctx.sources[:3],
                }
                await _save_triage_record(session_key, patient_id, validated, model_used)
            else:
                logger.warning("本轮 triage 未通过白名单校验，已丢弃 | session=%s", session_key)
        if validated is None and red_flag:
            # 命中危险信号，但模型没给出结构化结论 / 结论里的科室不在本轮白名单里
            # （危险信号场景通常不会去查科室，所以"急诊科"几乎必然不在白名单）。
            # 此时必须由服务端补发急诊级 triage，不能让急症提示因为白名单校验而消失。
            logger.warning(
                "命中危险信号但无有效结构化结论（payload=%s），服务端补发急诊提示 | session=%s",
                bool(triage_payload),
                session_key,
            )
            fallback = {
                "level": "emergency",
                "departmentId": None,
                "departmentName": "急诊科",
                "redFlag": True,
                "reason": "检测到危险症状关键词，请立即到急诊科就诊或拨打 120。",
                "sources": [],
            }
            yield "triage", fallback
            # 导诊记录仍要留痕（departmentId 允许为空）
            await _save_triage_record(
                session_key,
                patient_id,
                {
                    "symptoms": _red_flag_summary(message),
                    "durationText": "",
                    "severity": "重",
                    "redFlag": True,
                    "departmentId": None,
                    "departmentName": "急诊科",
                    "level": "emergency",
                    "reason": fallback["reason"],
                },
                model_used,
            )

        yield "step", {"step": "conclude", "detail": "整理结论与后续建议"}

        done: Dict[str, Any] = {
            "sessionKey": session_key,
            "modelUsed": model_used,
            "intent": _detect_intent(message, ctx, red_flag),
        }
        if settings.MOCK_MODE:
            done["mock"] = True
        yield "done", done

        logger.info(
            "问诊结束 | session=%s | model=%s | 工具=%s | 耗时=%.0fms",
            session_key,
            model_used,
            ",".join(ctx.called_tools) or "-",
            (time.perf_counter() - started) * 1000,
        )
    except Exception as exc:  # noqa: BLE001 - 最外层兜底，任何异常都要变成 error 事件
        logger.exception("问诊流异常 | session=%s", session_key)
        yield "error", {"message": f"服务内部异常：{type(exc).__name__}: {mask_text(str(exc), 200)}"}
        yield "done", {
            "sessionKey": session_key,
            "modelUsed": model_used,
            "intent": "emergency" if red_flag else "chat",
        }
