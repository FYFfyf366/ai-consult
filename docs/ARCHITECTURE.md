# 架构与分层约定

三层结构、各层职责边界、数据来源、Agent 组件映射、降级与安全基线。实现细节以代码为准，本文只记录「为什么这样分层、边界在哪里」。

## 一、总体架构

```
consult-vue（Vue 3 + JavaScript + Element Plus + Pinia）
   │  HTTP：/api/** 经 Vite 代理 → 8090；问诊用 fetch + ReadableStream 解析 SSE
   ▼
consult-server（Spring Boot 2.7.3 多模块：sky-common / sky-pojo / sky-server）
   │  - JWT 双通道：患者端 Header `authentication`，员工端 Header `token`
   │  - 业务读写、事务落库、SseEmitter 事件转发
   │  - 调 Agent 用 OkHttp（流式专用客户端不复用连接），Header `X-Internal-Token`
   ▼
consult-agent（FastAPI + LangChain 1.x create_agent + LangGraph AsyncSqliteSaver）
   │  - 7 个 @tool，经 httpx.AsyncClient 调后端 `/internal/tools/*`
   │  - 知识问答：Milvus `consult_knowledge`（DashScope embedding），缺失时降级 MySQL 关键词检索
   ▼
MySQL consult_db（15 张业务表） / Milvus consult_knowledge / SQLite app/data/consult.db（会话记忆）
```

### 一条问诊的完整链路

1. 患者在前端提交症状 → `POST /user/consult/stream`（`SseEmitter`）。
2. 后端 `ConsultationServiceImpl` 校验会话归属，按 `sessionKey` 加锁串行化，把消息交给 Agent `POST /api/v1/consult/stream`。
3. Agent 侧 `create_agent` 建图：模型决定调用哪些 `@tool`（科室 / 医生 / 排班 / 停诊 / 患者档案 / 预约 / 知识检索），工具回源后端 `/internal/tools/*` 实时查库。
4. Agent 产出 SSE 事件：`token / step / tool_call / tool_result / triage / source / done / error`，任何路径都以 `done` 收尾。
5. 后端边转发边聚合，流结束后在 `ConsultationPersistService` 的**单个事务**里落库：助手消息（含 `intent / tool_calls_json / retrieved_sources_json / model_used`）+ `triage_record` + 会话状态；任一步失败整批回滚。
6. 前端解析事件渲染追问、导诊卡、来源与预约入口。

## 二、后端分层（sky-take-out 风格）

| 模块 | 内容 | 约定 |
| --- | --- | --- |
| `sky-common` | `Result` / `PageResult`、常量、JWT、业务异常、`BaseContext`、`@AutoFill`、配置属性 | 不依赖业务 |
| `sky-pojo` | `entity` / `dto` / `vo` | entity 只映射表，不作为接口入参出参 |
| `sky-server` | `controller`（admin / user / internal）、`service` + `service/impl`、`mapper`（XML）、`config` / `interceptor` / `aspect` / `handler` / `agent` | Controller 只做参数校验与响应包装 |

### 关键约定

- **统一响应** `{"code":1,"msg":null,"data":...}`；分页 `{"total":n,"records":[...]}`。
- **鉴权三通道**（互不混用）：
  - 员工端 `/admin/**`：Header `token`，JWT 里带 `role`；`@RequireAdmin` 标注的接口只允许 `admin`，越权返回 HTTP 403。
  - 患者端 `/user/**`：Header `authentication`；登录 / 注册 / 公开科室医生排班查询放行。
  - 内部接口 `/internal/**`：Header `X-Internal-Token`，由 `InternalTokenInterceptor` 校验，不走 JWT。
- **医生也能用的后台页面**取下拉数据必须用只读的 `GET /admin/option/doctors`、`GET /admin/option/departments`，不能用 `/admin/doctor`、`/admin/department`（那是管理员接口，医生调会 403）。
- **落库规则**：① 前端中断/超时（回答被截断）不写助手消息与导诊记录；② 本轮只有 `error` 事件、没有回答文本时也不写助手消息（错误文案不能进病史，也不能被 checkpoint 回灌给模型）。
- **号源并发**：取消预约走 CAS（`update ... where id=? and status=?`），只有影响行数为 1 的那次才回补 `remaining_quota`；同患者对同排班只允许一个 `booked` 预约；过期排班不可预约。
- **并发控制**：同 `sessionKey` 串行；流式线程池 `AbortPolicy`，饱和时立即回 `event: error`「当前问诊并发已满」+ `done`。
- **LIKE 查询**：统一经 `SqlUtil.escapeLike` 转义 `%` `_`，XML 加 `escape '!'`。
- **数据库口令**：`application-dev.yml` 通过 `${SKY_DB_PASSWORD:}` 注入，不写明文；生产必须注入 `SKY_JWT_ADMIN_SECRET`、`SKY_JWT_USER_SECRET`、`SKY_INTERNAL_TOKEN`（`application.yml` 无默认值）。

## 三、Agent 层（FastAPI + LangChain 1.x + LangGraph）

| 能力 | 组件 / 文件 |
| --- | --- |
| Agent 建图 | `app/agents/consult_agent.py`：`create_agent(context_schema=ToolContext, checkpointer=AsyncSqliteSaver)` |
| 模型 | `init_chat_model`；候选来自后端 `/internal/tools/models`，没配 key 时回落 `.env` 的 `DASHSCOPE_API_KEY` / `DEEPSEEK_API_KEY` |
| 工具 | `app/tools/backend_tools.py`：`list_departments`、`list_doctors`、`list_schedules`、`get_his_changes`、`get_patient_profile`、`create_appointment`、`search_knowledge` |
| 多轮记忆 | `AsyncSqliteSaver`（`astream_events` 需要异步 checkpointer），`thread_id = sessionKey`，库 `app/data/consult.db` |
| 身份上下文 | 每次请求通过 `ToolRuntime` 下发 `ToolContext`；患者身份只取 `ctx.patient_id`，模型传不一致的 id 直接拒绝，防提示词注入越权 |
| 知识检索 | `app/rag/milvus_store.py`：Milvus `consult_knowledge` + DashScope `text-embedding-v3`；Embedding 不可用时降级后端 MySQL 关键词检索，`source.type=mysql_keyword_fallback` |
| SSE | `app/api/v1/consult.py` → `stream_consult_events`；事件由 `astream_events` 的模型 token / 工具调用转换而来 |

### 确定性约束（不依赖模型「听话」）

- **科室白名单**：`triage` 里的 `departmentId` 必须在本轮工具返回的科室集合内，非法结论丢弃并记日志。
- **危险信号**：`detect_red_flag` 命中服务端词表（胸痛、呼吸困难、喘不上气、意识不清、昏迷、大出血、剧烈头痛、抽搐、窒息、晕厥、吐血、心跳骤停）时，强制把 `level` 升级为 `emergency`、`redFlag=true`；即使模型没给结构化结论或给的科室不在白名单，服务端也会补发急诊级 `triage` 并落库。
- **无模型不编造**：模型未配置或调用失败，只发 `error` + `done(modelUsed=none)`，不产生任何医疗内容；命中危险信号时仍补发急诊级 `triage`（仅就医指引）。
- **知识问答可溯源**：回答只依据检索片段并附 `source` 事件；无命中就明确说未查到。
- **预约幂等**：同一「会话 + 患者 + 排班 + 日期 + 班次」在 10 分钟内只真实下单一次；一旦本轮执行过工具，不再换模型重跑整条链路。
- **索引重建单飞**：`POST /api/v1/knowledge/reindex` 重建中再次调用返回 409；先写影子 collection 再切名，重建期间线上检索仍可用。

### 流式协议

- `SSE` 帧格式：`event: <name>\ndata: <json>\n\n`。
- 事件：`token`（增量文本）、`step`（阶段提示）、`tool_call`、`tool_result`、`triage`、`source`、`done`、`error`。
- **任何路径都以 `done` 收尾**；异常路径先 `error` 再补 `done`。
- `done.intent`：`triage / health / booking / his_check / chat / emergency`。

## 四、前端

- Vue 3 + JavaScript（无 TS）+ Element Plus + Pinia + Vite；`vite.config.js` 把 `/api` 代理到 `http://127.0.0.1:8090` 并去掉前缀。
- 路由与菜单用 `requiresAdmin` 按角色过滤（`router/menus.js`、`router/index.js`），页面内管理员控件再用 `isAdmin` 隐藏，避免「点下去才 403」。
- 导诊字段前端统一走 `src/utils/format.js` 的 `normalizeTriage()`（管理端 VO 用 `recommendedXxx`，SSE 用 `departmentName/level`）。
- SSE 由 `fetch + ReadableStream` 手写解析（需要带 `authentication` header，`EventSource` 不支持自定义头）。
- nginx 反代 SSE 必须 `proxy_buffering off`、`gzip off`、`proxy_read_timeout ≥ 300s`（示例见 `consult-vue/nginx.conf.example`）。

## 五、数据与演示数据

- `schema.sql`：15 张表；`data.sql`：8 科室、10 医生、近 7 天排班与号源、3 条 HIS 停诊/加号、2 患者、11 个员工账号（1 管理员 + 10 医生）、10 篇知识文档、3 条提示词、2 个模型配置，可重复执行。
- **排班日期只在导入那一刻新鲜**：`data.sql` 里的 `CURDATE()` 求值一次，过几天会落到过去日期；用 `refresh_schedule.sql` 刷新近 7 天排班（幂等，不动已有预约）。
- 没有任何写死的「症状 → 科室 / 医生」映射；改库（改号源、加停诊）后同一问题的回答会随之变化，这是验收手段。
