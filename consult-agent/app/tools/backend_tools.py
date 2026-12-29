"""Agent 工具集：全部通过业务后端 /internal/tools/* 拿真实数据。

约束：
1. 任何工具失败都返回结构化错误字符串（ok=false + error），由模型如实告知用户，
   绝不返回编造数据；
2. 返回内容做裁剪（医生前 10 条、知识片段每段 ≤500 字）；
3. 每次请求的患者/会话信息通过 LangChain v1 的 ToolRuntime context 下发
   （create_agent(context_schema=ToolContext) + astream_events(..., context=ctx)），
   避免模型自己猜 patient_id，也避免 ContextVar 在工具执行上下文中丢失。
"""
import json
import time
from contextlib import asynccontextmanager
from dataclasses import dataclass, field
from datetime import date
from typing import Any, Dict, List, Optional

import asyncio

import httpx
from langchain.tools import ToolRuntime
from langchain_core.tools import tool

from app.common.config import settings
from app.common.logger import logger, mask_name, mask_text

MAX_DOCTORS = 10
MAX_CHUNK_CHARS = 500
MAX_SCHEDULES = 20
# 同一会话内预约的幂等窗口（秒）：模型重试/前端断流重发都不会重复下单
IDEMPOTENCY_TTL = 600


@dataclass
class ToolContext:
    """一次问诊请求内共享的工具上下文（部门白名单、检索来源、当前患者）。"""

    session_key: str = ""
    patient_id: Optional[int] = None
    departments: Dict[int, str] = field(default_factory=dict)  # id -> name
    doctors: Dict[int, str] = field(default_factory=dict)  # id -> name
    sources: List[Dict[str, Any]] = field(default_factory=list)
    called_tools: List[str] = field(default_factory=list)
    knowledge_searched: bool = False

    def remember_department(self, dept_id: Any, name: str) -> None:
        try:
            if dept_id is None or not name:
                return
            self.departments[int(dept_id)] = str(name)
        except (TypeError, ValueError):
            return

    def remember_doctor(self, doctor_id: Any, name: str) -> None:
        try:
            if doctor_id is None or not name:
                return
            self.doctors[int(doctor_id)] = str(name)
        except (TypeError, ValueError):
            return

    def department_id_by_name(self, name: str) -> Optional[int]:
        for dept_id, dept_name in self.departments.items():
            if dept_name == name:
                return dept_id
        return None


def ctx_of(runtime: Optional[ToolRuntime]) -> ToolContext:
    """从 ToolRuntime 取本次请求上下文；缺失时退回空上下文（不会编造数据）。"""
    ctx = getattr(runtime, "context", None)
    return ctx if isinstance(ctx, ToolContext) else ToolContext()


# ============================================================
# 后端 HTTP 客户端
# ============================================================
class BackendError(RuntimeError):
    pass


def _headers() -> Dict[str, str]:
    return {"X-Internal-Token": settings.INTERNAL_TOKEN, "Accept": "application/json"}


@asynccontextmanager
async def _client():
    """复用一个 httpx.AsyncClient（按事件循环绑定），避免每次工具调用都重新建连接/TLS 握手。"""
    client = await _shared_client()
    yield client


_shared: Dict[str, Any] = {"client": None, "loop": None}


async def _shared_client() -> httpx.AsyncClient:
    """取当前事件循环上的共享客户端；循环变了（测试/重启）就重建。"""
    loop = asyncio.get_running_loop()
    client = _shared["client"]
    if client is not None and _shared["loop"] is loop and not client.is_closed:
        return client
    if client is not None and not client.is_closed:
        try:
            await client.aclose()
        except Exception:  # noqa: BLE001 - 旧循环可能已关闭
            pass
    client = httpx.AsyncClient(
        base_url=settings.BACKEND_BASE_URL,
        headers=_headers(),
        timeout=httpx.Timeout(settings.BACKEND_TIMEOUT),
    )
    _shared["client"] = client
    _shared["loop"] = loop
    return client


async def aclose_shared_client() -> None:
    """服务关闭时调用，释放连接池。"""
    client = _shared.get("client")
    _shared["client"] = None
    _shared["loop"] = None
    if client is not None and not client.is_closed:
        try:
            await client.aclose()
        except Exception:  # noqa: BLE001
            pass


def _reset_idempotency() -> None:
    """测试用：清空预约幂等窗口。"""
    _appointment_ledger.clear()


_appointment_ledger: Dict[str, Any] = {}


def _unwrap(payload: Any) -> Any:
    """统一响应 {"code":1,"msg":null,"data":...} -> data。"""
    if not isinstance(payload, dict):
        raise BackendError("后端返回格式异常")
    if payload.get("code") != 1:
        raise BackendError(str(payload.get("msg") or "后端返回失败"))
    return payload.get("data")


def _clean_params(params: Optional[Dict[str, Any]]) -> Dict[str, Any]:
    if not params:
        return {}
    out: Dict[str, Any] = {}
    for key, value in params.items():
        if value is None:
            continue
        if isinstance(value, str) and value.strip() == "":
            continue
        if isinstance(value, int) and value <= 0:
            continue
        out[key] = value
    return out


async def backend_get(path: str, params: Optional[Dict[str, Any]] = None) -> Any:
    async with _client() as client:
        resp = await client.get(path, params=_clean_params(params))
        resp.raise_for_status()
        return _unwrap(resp.json())


async def backend_post(path: str, body: Dict[str, Any]) -> Any:
    async with _client() as client:
        resp = await client.post(path, json=body)
        resp.raise_for_status()
        return _unwrap(resp.json())


def _ok(**kwargs: Any) -> str:
    return json.dumps({"ok": True, **kwargs}, ensure_ascii=False)


def _fail(tool_name: str, action: str, exc: Exception) -> str:
    """工具失败：给模型一个明确的、不能编造的事实。"""
    if isinstance(exc, httpx.TimeoutException):
        detail = "后端接口超时"
    elif isinstance(exc, httpx.HTTPStatusError):
        detail = f"后端接口返回 HTTP {exc.response.status_code}"
    elif isinstance(exc, httpx.ConnectError):
        detail = "无法连接业务后端"
    elif isinstance(exc, BackendError):
        detail = str(exc)
    else:
        detail = f"{type(exc).__name__}: {exc}"
    logger.warning("工具失败 | tool=%s | %s | %s", tool_name, action, detail)
    return json.dumps(
        {
            "ok": False,
            "error": f"{action}失败：{detail}",
            "hint": "请如实告诉用户数据查询失败/暂未查到，并给出替代建议，禁止编造数据",
        },
        ensure_ascii=False,
    )


def _past_date_reply(value: str) -> Optional[str]:
    """日期兜底校验：格式错误或已过去时返回结构化错误，避免用幻觉日期查号源。"""
    text = (value or "").strip()
    if not text:
        return None
    try:
        target = date.fromisoformat(text)
    except ValueError:
        return json.dumps(
            {
                "ok": False,
                "error": f"日期格式不正确：{text}",
                "hint": f"请使用 YYYY-MM-DD 格式，今天是 {date.today().isoformat()}",
            },
            ensure_ascii=False,
        )
    if target < date.today():
        return json.dumps(
            {
                "ok": False,
                "error": f"查询日期 {text} 已过去",
                "hint": f"今天是 {date.today().isoformat()}，请改用今天或之后的日期重新查询",
            },
            ensure_ascii=False,
        )
    return None


def _log_tool(ctx: ToolContext, tool_name: str, args: Dict[str, Any], count: int, elapsed: float) -> None:
    ctx.called_tools.append(tool_name)
    # 参数里可能带用户口述的身份证/手机号（模型会把症状原文转成工具参数），落盘前统一脱敏
    logger.info(
        "工具调用 | session=%s | tool=%s | args=%s | 命中=%s | 耗时=%.0fms",
        ctx.session_key or "-",
        tool_name,
        mask_text(json.dumps(args, ensure_ascii=False), 200),
        count,
        elapsed * 1000,
    )


# ============================================================
# 工具定义
# ============================================================
@tool
async def list_departments(keyword: str = "", runtime: ToolRuntime[ToolContext] = None) -> str:
    """按关键词（症状/部位/科室名，如“咳嗽”“胸闷”“呼吸”）查询医院真实科室列表。

    返回科室的 id、name、code、location、description。推荐科室时只能使用本工具返回的科室。
    keyword 为空时返回全部科室。
    """
    started = time.perf_counter()
    ctx = ctx_of(runtime)
    try:
        data = await backend_get("/internal/tools/departments", {"keyword": keyword})
        items = data or []
        for item in items:
            ctx.remember_department(item.get("id"), item.get("name", ""))
        trimmed = [
            {
                "id": item.get("id"),
                "name": item.get("name"),
                "code": item.get("code"),
                "location": item.get("location"),
                "description": (item.get("description") or "")[:120],
            }
            for item in items[:20]
        ]
        _log_tool(ctx, "list_departments", {"keyword": keyword}, len(trimmed), time.perf_counter() - started)
        return _ok(count=len(trimmed), items=trimmed)
    except Exception as exc:  # noqa: BLE001 - 工具必须自己兜底
        return _fail("list_departments", "查询科室", exc)


@tool
async def list_doctors(
    department_id: Optional[int] = None,
    keyword: str = "",
    runtime: ToolRuntime[ToolContext] = None,
) -> str:
    """查询某科室（department_id 来自 list_departments 的返回值）下的真实医生列表。

    返回医生 id、name、departmentId、departmentName、title、specialty、introduction（最多 10 条）。
    """
    started = time.perf_counter()
    ctx = ctx_of(runtime)
    try:
        data = await backend_get(
            "/internal/tools/doctors", {"departmentId": department_id, "keyword": keyword}
        )
        items = data or []
        for item in items:
            ctx.remember_doctor(item.get("id"), item.get("name", ""))
            ctx.remember_department(item.get("departmentId"), item.get("departmentName", ""))
        trimmed = [
            {
                "id": item.get("id"),
                "name": item.get("name"),
                "departmentId": item.get("departmentId"),
                "departmentName": item.get("departmentName"),
                "title": item.get("title"),
                "specialty": (item.get("specialty") or "")[:100],
                "introduction": (item.get("introduction") or "")[:120],
            }
            for item in items[:MAX_DOCTORS]
        ]
        _log_tool(
            ctx,
            "list_doctors",
            {"department_id": department_id, "keyword": keyword},
            len(trimmed),
            time.perf_counter() - started,
        )
        return _ok(count=len(trimmed), items=trimmed)
    except Exception as exc:  # noqa: BLE001
        return _fail("list_doctors", "查询医生", exc)


@tool
async def list_schedules(
    doctor_id: Optional[int] = None,
    department_id: Optional[int] = None,
    date: str = "",
    shift: str = "",
    runtime: ToolRuntime[ToolContext] = None,
) -> str:
    """查询排班与剩余号源（真实数据）。date 格式 YYYY-MM-DD，shift 取 am/pm，可留空。

    返回 workDate、shift、startTime、endTime、totalQuota、remainingQuota、status。
    回答“有没有号”必须以此工具返回为准；remainingQuota<=0 说明该时段已无号。
    """
    started = time.perf_counter()
    ctx = ctx_of(runtime)
    bad_date = _past_date_reply(date)
    if bad_date:
        return bad_date
    try:
        data = await backend_get(
            "/internal/tools/schedules",
            {"doctorId": doctor_id, "departmentId": department_id, "date": date, "shift": shift},
        )
        items = data or []
        for item in items:
            ctx.remember_doctor(item.get("doctorId"), item.get("doctorName", ""))
            ctx.remember_department(item.get("departmentId"), item.get("departmentName", ""))
        trimmed = [
            {
                "id": item.get("id"),
                "doctorId": item.get("doctorId"),
                "doctorName": item.get("doctorName"),
                "departmentName": item.get("departmentName"),
                "workDate": item.get("workDate"),
                "shift": item.get("shift"),
                "startTime": item.get("startTime"),
                "endTime": item.get("endTime"),
                "remainingQuota": item.get("remainingQuota"),
                "totalQuota": item.get("totalQuota"),
                "status": item.get("status"),
            }
            for item in items[:MAX_SCHEDULES]
        ]
        _log_tool(
            ctx,
            "list_schedules",
            {"doctor_id": doctor_id, "department_id": department_id, "date": date, "shift": shift},
            len(trimmed),
            time.perf_counter() - started,
        )
        return _ok(count=len(trimmed), items=trimmed)
    except Exception as exc:  # noqa: BLE001
        return _fail("list_schedules", "查询排班号源", exc)


@tool
async def get_his_changes(
    date: str = "",
    doctor_id: Optional[int] = None,
    department_id: Optional[int] = None,
    runtime: ToolRuntime[ToolContext] = None,
) -> str:
    """查询 HIS 实时变动（停诊 stop / 加号 add），date 格式 YYYY-MM-DD。

    没有记录时说明“暂未查到停诊/加号记录”，禁止编造停诊信息。
    """
    started = time.perf_counter()
    ctx = ctx_of(runtime)
    bad_date = _past_date_reply(date)
    if bad_date:
        return bad_date
    try:
        data = await backend_get(
            "/internal/tools/his-changes",
            {"date": date, "doctorId": doctor_id, "departmentId": department_id},
        )
        items = data or []
        trimmed = [
            {
                "doctorId": item.get("doctorId"),
                "doctorName": item.get("doctorName"),
                "workDate": item.get("workDate"),
                "shift": item.get("shift"),
                "changeType": item.get("changeType"),
                "reason": (item.get("reason") or "")[:120],
            }
            for item in items[:20]
        ]
        _log_tool(
            ctx,
            "get_his_changes",
            {"date": date, "doctor_id": doctor_id, "department_id": department_id},
            len(trimmed),
            time.perf_counter() - started,
        )
        return _ok(count=len(trimmed), items=trimmed)
    except Exception as exc:  # noqa: BLE001
        return _fail("get_his_changes", "查询 HIS 变动", exc)


@tool
async def get_patient_profile(
    patient_id: Optional[int] = None, runtime: ToolRuntime[ToolContext] = None
) -> str:
    """查询当前患者档案（性别、年龄、过敏史、既往史）。只能查询当前登录患者。

    过敏史/既往史会影响就医建议，但不要在回答里复述完整隐私信息。
    """
    started = time.perf_counter()
    ctx = ctx_of(runtime)
    try:
        # 安全：只允许用本次请求上下文里的登录患者身份。
        # 绝不允许模型通过 patient_id 参数切换到其它患者（提示词注入可读写他人档案）。
        pid = ctx.patient_id
        if not pid:
            return json.dumps(
                {"ok": False, "error": "未获取到当前登录患者身份，无法查询档案", "hint": "请让用户登录后再试"},
                ensure_ascii=False,
            )
        if patient_id is not None and int(patient_id) != int(pid):
            logger.warning(
                "拒绝越权查询患者档案 | session=%s | ctx_pid=%s | tool_pid=%s",
                ctx.session_key or "-",
                pid,
                patient_id,
            )
            return json.dumps(
                {
                    "ok": False,
                    "error": "只能查询当前登录患者本人的档案",
                    "hint": "请直接使用系统已绑定的当前患者信息，不要向用户索要或猜测患者ID",
                },
                ensure_ascii=False,
            )
        data = await backend_get(f"/internal/tools/patients/{int(pid)}")
        if not data:
            return json.dumps(
                {"ok": False, "error": "暂未查到该患者档案", "hint": "请继续基于用户口述采集信息"},
                ensure_ascii=False,
            )
        profile = {
            "id": data.get("id"),
            # 姓名不下发给模型/前端预览，只保留姓氏首字
            "name": mask_name(data.get("name") or ""),
            "gender": data.get("gender"),
            "age": data.get("age"),
            "allergyHistory": mask_text(data.get("allergyHistory") or "", 80),
            "pastHistory": mask_text(data.get("pastHistory") or "", 120),
        }
        _log_tool(ctx, "get_patient_profile", {"patient_id": pid}, 1, time.perf_counter() - started)
        return _ok(count=1, items=profile)
    except Exception as exc:  # noqa: BLE001
        return _fail("get_patient_profile", "查询患者档案", exc)


@tool
async def create_appointment(
    schedule_id: int,
    doctor_id: int,
    department_id: int,
    date: str,
    shift: str,
    patient_id: Optional[int] = None,
    session_key: str = "",
    runtime: ToolRuntime[ToolContext] = None,
) -> str:
    """创建预约（必须先用 list_schedules 确认有剩余号源，且用户明确同意后才调用）。

    参数取自 list_schedules / list_doctors 的真实返回值；sessionKey 与 patientId 由系统上下文提供。
    同一会话内同一排班只允许成功下单一次（幂等）。
    """
    started = time.perf_counter()
    ctx = ctx_of(runtime)
    try:
        # 安全：患者身份只能来自请求上下文，禁止模型用参数切换患者
        pid = ctx.patient_id
        if not pid:
            return json.dumps(
                {"ok": False, "error": "未获取到当前登录患者身份，无法创建预约", "hint": "请提示用户登录后再预约"},
                ensure_ascii=False,
            )
        if patient_id is not None and int(patient_id) != int(pid):
            logger.warning(
                "拒绝越权创建预约 | session=%s | ctx_pid=%s | tool_pid=%s",
                ctx.session_key or "-",
                pid,
                patient_id,
            )
            return json.dumps(
                {
                    "ok": False,
                    "error": "只能为当前登录患者本人创建预约",
                    "hint": "请直接使用系统已绑定的当前患者信息，不要向用户索要或猜测患者ID",
                },
                ensure_ascii=False,
            )

        # 日期校验：模型可能传过去日期或非 YYYY-MM-DD 文本
        bad_date = _past_date_reply(date)
        if bad_date:
            return bad_date
        if not (date or "").strip():
            return json.dumps(
                {
                    "ok": False,
                    "error": "缺少就诊日期",
                    "hint": f"请先用 list_schedules 查到真实排班，再按 workDate 传 YYYY-MM-DD（今天是 {date.today().isoformat()}）",
                },
                ensure_ascii=False,
            )

        # 白名单校验：科室/医生必须来自本轮工具返回的真实数据，避免模型自造 id
        if ctx.departments and int(department_id) not in ctx.departments:
            logger.warning(
                "拒绝预约：科室不在本轮白名单 | session=%s | dept=%s | 白名单=%s",
                ctx.session_key or "-",
                department_id,
                list(ctx.departments),
            )
            return json.dumps(
                {
                    "ok": False,
                    "error": f"科室 id={department_id} 不在本轮查询结果中",
                    "hint": "请先调用 list_departments / list_doctors / list_schedules 取得真实 id 后再预约",
                },
                ensure_ascii=False,
            )
        if ctx.doctors and int(doctor_id) not in ctx.doctors:
            logger.warning(
                "拒绝预约：医生不在本轮白名单 | session=%s | doctor=%s",
                ctx.session_key or "-",
                doctor_id,
            )
            return json.dumps(
                {
                    "ok": False,
                    "error": f"医生 id={doctor_id} 不在本轮查询结果中",
                    "hint": "请先调用 list_doctors / list_schedules 取得真实医生 id 后再预约",
                },
                ensure_ascii=False,
            )

        # 幂等：模型回退重试 / 前端断流重发都会再次进入本工具，这里挡住重复下单
        ledger_key = f"{ctx.session_key}|{int(pid)}|{int(schedule_id)}|{(date or '').strip()}|{(shift or '').strip()}"
        now = time.time()
        hit = _appointment_ledger.get(ledger_key)
        if hit and now - hit["ts"] < IDEMPOTENCY_TTL:
            logger.info("预约幂等命中，复用上次结果 | session=%s | key=%s", ctx.session_key or "-", ledger_key)
            return _ok(
                count=1,
                appointmentId=hit["data"].get("id"),
                appointmentNo=hit["data"].get("appointmentNo"),
                message="该班次已预约成功（重复请求已合并，未重复下单）",
                idempotent=True,
            )

        body = {
            "patientId": int(pid),
            "doctorId": int(doctor_id),
            "departmentId": int(department_id),
            "scheduleId": int(schedule_id),
            "date": date,
            "shift": shift,
            "sessionKey": ctx.session_key or session_key,
        }
        data = await backend_post("/internal/tools/appointments", body) or {}
        _appointment_ledger[ledger_key] = {"ts": now, "data": data}
        _log_tool(ctx, "create_appointment", body, 1, time.perf_counter() - started)
        return _ok(
            count=1,
            appointmentId=data.get("id"),
            appointmentNo=data.get("appointmentNo"),
            message="预约创建成功",
        )
    except Exception as exc:  # noqa: BLE001
        return _fail("create_appointment", "创建预约", exc)


@tool
async def search_knowledge(
    query: str, top_k: int = 4, runtime: ToolRuntime[ToolContext] = None
) -> str:
    """检索院内知识库（就诊流程、科室介绍、护理须知、挂号规则等）。

    健康咨询类问题必须先用本工具检索，且只依据返回片段作答并说明来源标题。
    检索不到或知识库不可用时必须如实说明，禁止凭记忆编造医学知识。
    """
    started = time.perf_counter()
    from app.rag.milvus_store import MilvusUnavailable, search_knowledge as vector_search

    ctx = ctx_of(runtime)
    ctx.knowledge_searched = True
    retrieval = "milvus"
    try:
        hits = await vector_search(query, top_k or 4)
    except MilvusUnavailable as exc:
        # Milvus / embedding 不可用时的兜底：走后端 MySQL 关键词检索，并明确标注来源类型
        logger.warning("Milvus 不可用，降级 MySQL 关键词检索 | %s", exc)
        try:
            raw = await backend_get(
                "/internal/tools/knowledge/search", {"keyword": query, "topK": top_k or 4}
            )
        except Exception as fallback_exc:  # noqa: BLE001
            logger.warning("知识库兜底检索失败 | %s", type(fallback_exc).__name__)
            return json.dumps(
                {
                    "ok": False,
                    "error": "知识库检索失败：向量库与关键词检索均不可用",
                    "hint": "请如实告知知识库暂不可用，建议咨询医生或到院就诊，禁止编造内容",
                },
                ensure_ascii=False,
            )
        hits = [
            {
                "title": h.get("title") or "",
                "chunkId": h.get("chunkId"),
                "content": h.get("content") or "",
                "score": h.get("score"),
            }
            for h in (raw or [])
            if isinstance(h, dict)
        ]
        retrieval = "mysql_keyword_fallback"
    except Exception as exc:  # noqa: BLE001
        logger.warning("知识库检索失败 | %s", type(exc).__name__)
        return json.dumps(
            {
                "ok": False,
                "error": f"知识库检索失败：{type(exc).__name__}: {exc}"[:300],
                "hint": "请如实告知知识库暂不可用，建议咨询医生或到院就诊，禁止编造内容",
            },
            ensure_ascii=False,
        )

    if not hits:
        _log_tool(ctx, "search_knowledge", {"query": query}, 0, time.perf_counter() - started)
        return json.dumps(
            {
                "ok": True,
                "count": 0,
                "items": [],
                "message": "知识库暂未检索到相关内容",
            },
            ensure_ascii=False,
        )

    items = []
    for hit in hits:
        content = (hit.get("content") or "")[:MAX_CHUNK_CHARS]
        item = {
            "title": hit.get("title") or "",
            "chunkId": hit.get("chunkId"),
            "content": content,
            "score": hit.get("score"),
        }
        items.append(item)
        # 来源类型如实标注：向量检索命中写 knowledge，MySQL 关键词兜底写 mysql_keyword_fallback，
        # 前端才能区分是否降级（历史实现一律写成 knowledge）
        ctx.sources.append(
            {
                "type": "knowledge" if retrieval == "milvus" else retrieval,
                "title": item["title"],
                "chunk": content[:300],
            }
        )
    _log_tool(ctx, "search_knowledge", {"query": query}, len(items), time.perf_counter() - started)
    return _ok(count=len(items), retrieval=retrieval, items=items)


ALL_TOOLS = [
    list_departments,
    list_doctors,
    list_schedules,
    get_his_changes,
    get_patient_profile,
    create_appointment,
    search_knowledge,
]
