# consult-agent（医疗导诊 Agent）

FastAPI + LangChain v1（`create_agent` / `init_chat_model` / `@tool`）+ LangGraph `AsyncSqliteSaver` + Milvus RAG。
所有科室、医生、排班、号源、停诊、预约信息都来自业务后端 `/internal/tools/*` 的真实数据；
模型未配置或调用失败时只返回明确的失败说明，**不会编造任何医疗结论**。

## 1. 目录

```
consult-agent/
  app/main.py                  FastAPI 入口（/api/v1/health）
  app/api/v1/consult.py        流式问诊 / 会话历史 / 知识库重建
  app/agents/consult_agent.py  create_agent + AsyncSqliteSaver + 默认系统提示词 + SSE 事件
  app/tools/backend_tools.py   @tool（httpx.AsyncClient 调后端，X-Internal-Token，10s 超时）
  app/rag/milvus_store.py      Milvus consult_knowledge + DashScope text-embedding-v3
  app/models/schemas.py        出入参与后端数据形状
  app/common/config.py         .env 配置
  app/common/logger.py         日志 + 手机号/身份证/过敏史脱敏
  scripts/ingest_knowledge.py  已发布知识文档 -> 分片 -> Milvus
  app/data/consult.db          AsyncSqliteSaver 会话库（首次启动自动创建）
```

## 2. 启动

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
Copy-Item .env.example .env      # 填 DASHSCOPE_API_KEY（可选 DEEPSEEK_API_KEY）
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8010 --timeout-keep-alive 65
```

> `--timeout-keep-alive 65` **必须加**：uvicorn 默认只有 5 秒，而后端 OkHttp 会复用连接，
> 两次问诊间隔超过 5 秒就会拿到已被本服务静默关闭的陈旧连接而报「连接被中止」，用户看到的是
> 「Agent 当前不可达」但服务其实正常。（用 `python -m app.main` 启动时该值已写在代码里。）

> 端口固定 **8010**（8001 被其他项目占用）。依赖：Milvus `localhost:19530`、
> 业务后端 `http://127.0.0.1:8090`（未启动时工具会返回“无法连接业务后端”，不会崩）。

## 3. 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/v1/health` | 不带令牌只返回 `{status}`；带 `X-Internal-Token` 才返回 `{status, model, mock, milvus, backend, llmKeyConfigured}` |
| POST | `/api/v1/consult/stream` | `{sessionKey, patientId, message}` → SSE，需 `X-Internal-Token` |
| GET | `/api/v1/consult/messages?thread_id=` | 从 checkpointer 读历史 |
| DELETE | `/api/v1/consult/messages?thread_id=` | 删除该 thread |
| POST | `/api/v1/knowledge/reindex` | 拉后端已发布文档重建 Milvus 索引（单飞，重建中再次调用返回 409） |

SSE 事件（`event: X\ndata: {...}\n\n`）：`token` `step` `tool_call` `tool_result` `triage` `source` `done` `error`。
**任何路径都以 `done` 收尾**（异常路径会先 `error` 再补 `done`）。

## 4. 与后端/前端对接注意

- 后端所有 `/internal/tools/*` 需实现统一响应 `{"code":1,"msg":null,"data":...}`，Agent 只取 `data`。
- 会话记忆：`thread_id = sessionKey`，库文件 `app/data/consult.db`。因为 `astream_events` 需要异步
  checkpointer（同步 `SqliteSaver` 会抛 `does not support async operations`），实现上使用同一 sqlite 文件的
  `AsyncSqliteSaver`（`langgraph.checkpoint.sqlite.aio`，`aiosqlite` 驱动），`setup()` 在启动时执行；
  连接在 lifespan 结束时显式关闭（否则 WAL 长期不做 checkpoint，`consult.db-wal` 会一直增长）。
- 每次请求的患者/会话信息通过 LangChain v1 的 `ToolRuntime` 上下文下发
  （`create_agent(context_schema=ToolContext)` + `astream_events(..., context=ctx)`）。
  **患者身份只取 `ctx.patient_id`**：工具上的 `patient_id` 参数不再作为回退来源，模型传了与登录身份不一致的 id 会直接拒绝，
  防止提示词注入读写他人档案/预约。
- 后端未实现 `GET /internal/tools/prompts?key=consult_system` 时，服务自动使用内置
  `DEFAULT_SYSTEM_PROMPT`（启动日志会打印“提示词来源=default”）。agent 缓存键包含提示词指纹与当天日期，
  所以后端改了 `prompt_config` 之后新请求会立刻用上新提示词，服务跨天运行也不会用错「今天」。
- `done.intent` 取值：`triage / health / booking / his_check / chat / emergency`，供后端落库。
- `triage` 事件中的 `departmentId` 已通过“本轮工具返回的科室白名单”校验，非法结论会被丢弃并记日志。
  **危险信号例外**：`detect_red_flag` 命中时服务端会强制把 `level` 升级为 `emergency`；
  若模型没给结构化结论、或它给的科室（如「急诊科」）不在白名单里，服务端会补发一条
  `level=emergency / redFlag=true / departmentId=null` 的 `triage` 并回写后端，急症提示不会因为校验而消失。
- `create_appointment` 有幂等保护：同一「会话+患者+排班+日期+班次」在 10 分钟内只真实下单一次，
  模型回退重试或前端断流重发都不会重复挂号；并且一旦本轮已经执行过工具，就不再换模型重跑整条链路。
- 知识库降级：`search_knowledge` 走 MySQL 兜底时，`source.type` 标成 `mysql_keyword_fallback`，不再伪装成 `knowledge`。
- 重建索引不再「先 drop 再插」：先写影子 collection，写完再改名切换，重建期间线上检索依然可用。
- 后端工具未提供 `/internal/tools/prompts`、`/internal/tools/knowledge/docs` 的写接口，
  知识重建只写 Milvus（`knowledge_chunk` 元数据由后端自己维护）。
- 无 API key 时：`health.status` 为 `degraded`，stream 只发 `error` + `done(modelUsed=none)`；
  若此时命中危险信号，还会补发一条急诊级 `triage`（只给就医指引，不给任何诊断）。

## 5. 知识库入库

```powershell
.\.venv\Scripts\python.exe scripts\ingest_knowledge.py --dry-run   # 只看分片
.\.venv\Scripts\python.exe scripts\ingest_knowledge.py             # 写入 Milvus
```

## 6. 单元测试（pytest，80 条）

```powershell
.\.venv\Scripts\python.exe -m pip install pytest
.\.venv\Scripts\python.exe -m pytest -q      # 80 passed
```

| 文件 | 覆盖内容 |
| --- | --- |
| `tests/conftest.py` | 导入 `app.*` 前把 key 置空、`CONSULT_DB_PATH` 指向临时目录；autouse 装置禁止真实网络（`httpx.AsyncClient.send` 直接抛 ConnectError），保证**不调真实模型/后端/Milvus**；每个用例重置预约幂等账本与 checkpointer |
| `tests/test_text_and_flags.py` | 危险信号识别、`_summarize_tool_output`（dict/list/ok=false/预约单号/非 JSON）、`_detect_intent` 六种意图、`_past_date_reply` |
| `tests/test_tools.py` | 7 个工具的字段裁剪、后端不可达/超时/`code≠1` 的结构化失败、`search_knowledge` 的 Milvus→MySQL 关键词降级链与 `source.type` 标注、患者档案姓名脱敏、**患者身份防越权**、预约日期校验/科室白名单/**幂等** |
| `tests/test_triage_parse.py` | 导诊 json 解析（含**无 ``` 围栏的裸 JSON**）、科室白名单校验、非法 level 丢弃、名称反查 id、**危险信号强制升级 emergency** |
| `tests/test_stream_events.py` | `stream_consult_events` 的事件顺序（step→tool_call→tool_result→token→done）与 done 字段；模型未配置时只发 `error`+`done(modelUsed=none)`；**危险信号下强制 emergency / 白名单拒绝后仍补发急诊 triage** |

未覆盖：FastAPI 路由/鉴权、`get_messages/clear_thread` 与 checkpointer、Milvus 真实读写、真实模型联调（这些走手工端到端验证）。
