# AI 智能问诊系统（Vue3 + Spring Boot 2.7.3 + FastAPI/LangChain/LangGraph）

患者用自然语言描述不适 → Agent 多轮追问 → 实时查库给出科室/医生/号源/预约入口；健康咨询走院内知识库检索。
**所有科室、医生、排班、号源、停诊信息均来自 MySQL 实时查询；知识回答只依据检索片段；不写死任何"症状 → 科室/医生"映射。**

```
consult-vue（Vue3 + JS + Element Plus）
   │ fetch + SSE（带 authentication header）
consult-server（Spring Boot 2.7.3 多模块，JWT、业务数据、SseEmitter 转发）
   │ OkHttp 流式，Header X-Internal-Token
consult-agent（FastAPI + LangChain v1 create_agent + LangGraph AsyncSqliteSaver）
   │ @tool → /internal/tools/*
MySQL consult_db ／ Milvus consult_knowledge ／ SQLite app/data/consult.db（会话记忆）
```

## 1. 目录结构

```
ai-consult/
├── consult-vue/       # 前端（Vue3 + JavaScript，无 TS）
├── consult-server/    # 业务后端（sky-common / sky-pojo / sky-server）
├── consult-agent/     # Agent 服务（FastAPI + LangChain + LangGraph）
├── docs/              # 架构 / 接口契约 / 验收清单 / 实测记录 / 评测集
│   └── eval/triage-eval-cases.json   # 25 题导诊评测集
└── scripts/
    └── eval_triage.py                # 评测脚本（static 结构自检 / e2e 端到端）
```

各子工程另有自己的 README（启动细节、内部约定）。文档索引：
[架构与分层](docs/ARCHITECTURE.md) · [接口契约](docs/API-CONTRACT.md) · [验收清单](docs/ACCEPTANCE.md) · [实测记录](docs/VERIFICATION.md)。

## 2. 端口约定（本机实测环境）

| 服务 | 端口 | 说明 |
|---|---|---|
| MySQL | 3306 | 库 `consult_db`，账号 `root`，密码由环境变量 `SKY_DB_PASSWORD` 注入（`application-dev.yml` 不写明文） |
| Milvus | 19530 | 向量库，本机已部署 |
| consult-server | **8090** | `SERVER_PORT` 可覆盖；本机 8080 被其他项目占用，故不使用 8080 |
| consult-agent | **8010** | `.env` 的 `PORT`；本机 8001 被其他项目占用 |
| consult-vue | 5173 | 被占用时 Vite 自动顺延（如 5181） |

后端 `sky.agent.base-url=${AGENT_BASE_URL:http://127.0.0.1:8010}`，Agent `.env` 的 `BACKEND_BASE_URL=http://127.0.0.1:8090`，两边必须一致；
内部接口统一 Header `X-Internal-Token: consult-internal-2026`（后端 `sky.agent.internal-token` 与 Agent `.env` 的 `INTERNAL_TOKEN`）。

## 3. 启动顺序

### ① 初始化数据库（首次 / 重置演示数据）

```powershell
# 先设置数据库密码（后端 application-dev.yml 通过 ${SKY_DB_PASSWORD} 读取）
$env:SKY_DB_PASSWORD = '<你的 MySQL 密码>'
$mysql = 'mysql'   # 确保 mysql 客户端在 PATH 中，或写成你的完整路径
& $mysql -uroot "-p$env:SKY_DB_PASSWORD" --default-character-set=utf8mb4 -e "source consult-server/sky-server/src/main/resources/db/schema.sql"
& $mysql -uroot "-p$env:SKY_DB_PASSWORD" --default-character-set=utf8mb4 -e "source consult-server/sky-server/src/main/resources/db/data.sql"
```

- `schema.sql`：15 张表（employee/patient/department/doctor/doctor_schedule/his_schedule_change/consultation_session/consultation_message/triage_record/appointment/knowledge_doc/knowledge_chunk/llm_model/prompt_config/audit_log）。
- `data.sql`：8 个科室、10 名医生、**近 7 天** am/pm 排班与号源、3 条 HIS 停诊/加号、2 名患者、11 个员工账号（1 个 admin + 10 个由 doctor 表派生的医生账号）、10 篇知识文档、3 条提示词、2 个模型配置。可重复执行（先 TRUNCATE 再插入）。
- **排班日期只在导入那一刻新鲜**：`data.sql` 里的 `CURDATE()` 是求值一次的，导入后过几天就会全部落到过去日期，问诊会回答「今天没有号源」。届时执行下面的刷新脚本即可（可反复执行，不会动已有预约）：

```powershell
& $mysql -uroot "-p$env:SKY_DB_PASSWORD" --default-character-set=utf8mb4 -D consult_db -e "source consult-server/sky-server/src/main/resources/db/refresh_schedule.sql"
```

- 演示账号密码存在表里的是**加盐 MD5**（`md5("consult$" + 明文)`），`123456` 对应 `f0ccb8c923fc40b2abf7f70dd7b6dfa0`；`Md5Util.matches` 同时兼容旧的无盐摘要，所以老数据也能登录。


### ② 启动后端（IDEA 打开 `consult-server`，运行 `SkyApplication`）

```powershell
$env:JAVA_HOME = '<你的 JDK 17 或 JDK 21 安装目录>'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
cd consult-server
mvn -DskipTests package
java -jar sky-server\target\sky-server-1.0-SNAPSHOT.jar
```

- 默认端口 8090，可用 `SERVER_PORT` 覆盖；`spring.profiles.active=dev`。
- 接口文档：`http://127.0.0.1:8090/doc.html`。
- 需要环境变量 `SKY_DB_PASSWORD`（数据库密码，见第 2 节）；不需要 Redis（虽然依赖保留了 Redis starter，但运行期未使用，本机未启动 Redis 也能正常起服务）。
- **JDK 17 与 JDK 21 都能构建**（`.idea/misc.xml` 里项目 SDK 是 `ms-21`，也就是 JDK 21）：
  父 pom 已把 `lombok.version` 固定到 **1.18.34**（spring-boot 2.7.3 默认的 1.18.24 不支持 JDK 21 的
  javac，注解处理阶段会报 `NoSuchFieldError: JCTree$JCImport ... qualid`），并用
  `maven.compiler.release=8` 锁死 Java 8 语言级别与 API 面。
  > **在 IDEA 里构建前先点一次 Maven 面板的「重新加载项目 / Reload All Maven Projects」**，
  > 让 IDE 换成 lombok 1.18.34；否则 IDEA 仍会用缓存里的旧版 lombok，报同样的错。

### ③ 启动 Agent（PyCharm 打开 `consult-agent`，或命令行）

```powershell
cd consult-agent
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
copy .env.example .env      # 首次：填入 DASHSCOPE_API_KEY / DEEPSEEK_API_KEY
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8010 --timeout-keep-alive 65
```

> `--timeout-keep-alive 65` 不是可选项：uvicorn 默认只有 5 秒，而后端 OkHttp 会复用连接，
> 两次问诊间隔超过 5 秒就会拿到已被服务端关闭的陈旧连接而报「连接被中止」。
> 后端侧也已配合（流式专用 OkHttp 客户端不复用连接，见 `AgentConfig#agentStreamOkHttpClient`）。

- 健康检查：`GET http://127.0.0.1:8010/api/v1/health` → `{status, model, mock, milvus, backend}`。
- 知识库写入 Milvus（需要 `DASHSCOPE_API_KEY` 做 embedding）：后台"知识库 → 重建索引"按钮，或
  `POST http://127.0.0.1:8010/api/v1/knowledge/reindex`（也可 `python scripts/ingest_knowledge.py`）。
- 未配置 DashScope Key 时：`search_knowledge` 自动降级为后端 MySQL 关键词检索（返回 `retrieval=mysql_keyword_fallback`，来源仍来自 `knowledge_doc`），不会伪造来源。
- 未配置任何模型 Key 时：`/consult/stream` 直接返回 `event: error`「模型未配置…」，不产生任何医疗内容（`MOCK_MODE=false`）。

### ④ 启动前端（VSCode 打开 `consult-vue`）

```powershell
cd consult-vue
npm install
npm run dev      # 5173（被占用自动顺延）
```

`vite.config.js` 已配置代理：`/api → http://127.0.0.1:8090`，并去掉 `/api` 前缀。

> **`npm run dev` 起没起来的判断**：正常输出是这样，看到它就说明起来了 ——
> ```
>   VITE v5.4.21  ready in 933 ms
>   ➜  Local:   http://localhost:5173/
> ```
> `vite.config.js` 里已设 `css.preprocessorOptions.scss.api = 'modern'`。
> 不设的话 Vite 5 会走 Sass 的 legacy JS API，而 sass 1.109 会狂刷
> `Deprecation Warning [legacy-js-api]`，把这些 `ready` / `Local` 行挤出终端可视区，
> 很容易误以为 dev server 没启动。**不要删这个配置。**
>
> 最快的确认方式不是看终端，而是直接访问：`http://localhost:5173/`（或
> `Invoke-WebRequest http://127.0.0.1:5173/`）；再确认代理通了：
> `http://localhost:5173/api/user/department/list` 应返回 8 个科室的 JSON。
> 注意 `VITE_API_BASE_URL=/api`，所以浏览器里要访问**带 `/api` 前缀**的地址。

## 4. 默认账号

**员工（后台）**——密码统一 `123456`：

| 账号 | 姓名 | 角色 | 科室 | 能进哪些页面 |
|---|---|---|---|---|
| `admin` | 系统管理员 | `admin` | — | 全部 |
| `doctor01` | 张伟 | `doctor` | 内科 | 工作台、排班号源、HIS 停诊、问诊记录 |
| `doctor02` | 李静 | `doctor` | 内科 | 同上 |
| `doctor03` | 王强 | `doctor` | 呼吸内科 | 同上 |
| `doctor04` | 赵敏 | `doctor` | 呼吸内科 | 同上 |
| `doctor05` | 陈立 | `doctor` | 消化内科 | 同上 |
| `doctor06` | 刘洋 | `doctor` | 心内科 | 同上 |
| `doctor07` | 孙鹏 | `doctor` | 骨科 | 同上 |
| `doctor08` | 周慧 | `doctor` | 儿科 | 同上 |
| `doctor09` | 吴丹 | `doctor` | 皮肤科 | 同上 |
| `doctor10` | 郑浩 | `doctor` | 急诊科 | 同上 |

> 命名约定：**`doctorNN` ↔ 医生表 `doctor.id = NN`**（`doctor.employee_id` 双向对应）。
> 这 10 个账号由 `data.sql` 从 `doctor` 表**派生**生成，往 `doctor` 表加医生后重导数据即自动带账号。
> 已有数据不想重导时，用 `db/add_doctor_accounts.sql`（可重复执行、不清表、不丢业务数据）。
>
> ⚠️ 王强的账号由原来的 `doctor01` 改成了 **`doctor03`**（按新约定对齐医生 id）。

**患者（前端）**：

| 账号 | 密码 | 说明 |
|---|---|---|
| `13800000001` | 123456 | 张小明，有过敏史 |
| `13800000002` | 123456 | 李小红，既往史不同（用于验证"不同患者不同结论"） |

**后台权限口径（前后端一致）**：

| 功能 | admin | doctor |
|---|---|---|
| 工作台、排班号源、HIS 停诊、问诊记录（查看） | ✅ | ✅ |
| 科室管理、医生管理、知识库、模型配置（含提示词）、审计日志 | ✅ | ❌ 403 |
| 写入质检备注 | ✅ | ❌ 403 |

医生的侧边栏里根本不会出现那几个管理页面（前端 `requiresAdmin`），直接敲 URL 也会被路由挡回 `/dashboard`，后端再兜一层 403。

> 另外：工作台 / 排班号源 / HIS 停诊 里的「医生、科室」下拉走的是只读接口
> `GET /admin/option/doctors`、`GET /admin/option/departments`（任何员工角色都能调），
> **不要**再用 `/admin/doctor`、`/admin/department` 取下拉数据 —— 那两个是管理员的管理接口，
> 医生调会 403，页面上会弹「该功能仅管理员可用」，医生姓名还会退化成「医生#7」。
> 问诊记录页的质检备注输入区对医生角色是隐藏的（`v-if="isAdmin"`）。

## 5. 关键接口与事件协议

- 统一响应 `{"code":1,"msg":null,"data":...}`；分页 `{"total":n,"records":[...]}`；患者端 Header `authentication`，员工端 `token`。
- 问诊主链路：`POST /user/consult/stream`（`SseEmitter`，`text/event-stream;charset=UTF-8`）→ Agent `POST /api/v1/consult/stream` → 逐事件转发。
- SSE 事件：`token / step / tool_call / tool_result / triage / source / done / error`，格式：
  ```
  event: token
  data: {"text":"..."}
  ```
  - **任何路径都必须以 `done` 收尾**（后端转发层与 Agent 都会在 `error` 之后补齐 `done`）；前端按 `done` 收尾。
  - `source.type`：向量检索命中是 `knowledge`，MySQL 关键词兜底是 `mysql_keyword_fallback`。
- 可追溯字段：助手消息落库 `intent / tool_calls_json / retrieved_sources_json / model_used`；导诊结果落 `triage_record`（Agent 回写与 SSE 事件两路提交按"会话+科室+级别+理由"去重）。
- 落库规则：以下两种情况**不写**助手消息（也不会把错误文案当回答存进病史）：① 前端中断/超时，回答被截断；② 本轮根本没有回答文本（只有 `error` 事件）。三处写入（助手消息 + `triage_record` + 会话状态）由 `ConsultationPersistService` 在**单个事务**里完成，任一步失败整批回滚。
- Agent 真实使用：`langchain.agents.create_agent` + `init_chat_model` + `@tool` + LangGraph checkpointer（`thread_id = sessionKey`，库 `consult-agent/app/data/consult.db`）。因 `astream_events` 要求异步，checkpointer 使用同包的 `AsyncSqliteSaver`（同步 `SqliteSaver` 在异步流式下会抛 `does not support async operations`）。

## 6. 验收用例（本机均已实测）

1. **输入驱动**：输入"我不舒服" → 只追问具体症状，不给科室；输入"咳嗽三天有黄痰" → 追问/给出呼吸内科方向，不同回答走向不同科室（实测"上腹隐痛+反酸"→ 消化内科）。
2. **数据驱动（务必现场改库验证）**
   - 问"今天呼吸内科还有号吗？"→ 工具 `list_schedules(date=今天)` 返回 4 条真实班次；把后台某医生该时段 `remaining_quota` 改为 0 后重问，回答随之变化（实测号源 2/16/17/16 → 扣减后变化）。
   - 往 `his_schedule_change` 插入一条呼吸内科停诊记录后重问"今天有停诊吗"，回答出现该停诊；删除后重问变成"暂未查到"。
3. **预约闭环**：预约成功 `remaining_quota` 真实 -1，取消后 +1；`remaining_quota=0` 时返回"号源不足"。
4. **不确定性**：知识库没有的问题（如"罕见病 xxx 怎么办"）→ 明确"知识库暂未查到/信息不足，建议线下就医"，不编造。
5. **降级**：停掉 Agent 或后端内部接口 → 前端收到 `event: error`（含客观原因），不返回假答案。
6. **危险信号**：输入"胸痛、呼吸困难、出冷汗" → 首句提示立即急诊/120，`triage.redFlag=true`/`level=emergency`，不推荐普通门诊。
7. **可追溯 + 多轮记忆**：管理端"问诊记录 → 详情"可见 `tool_calls_json`、`retrieved_sources_json`、导诊结果；刷新页面后历史消息仍在（LangGraph checkpointer）。
8. **风格一致**：Vue3 + JavaScript + Element Plus + Pinia；Spring Boot 2.7.3 多模块 + MyBatis XML + `Result/PageResult` + JWT 拦截器 + `@AutoFill`；前端无 TypeScript。

## 7. 已实测结果（本机）

- 后端：`mvn package` BUILD SUCCESS；8090 启动；`/user/department/list`、员工/患者登录、管理端分页、`/internal/tools/*`（含 `prompts`）均 `code=1`；内部接口无 token → 401；医生账号访问 `@RequireAdmin` 接口 → 403。
- Agent：langchain 1.7.1 / langgraph 1.3.5；health（带内部令牌）`{"status":"ok","model":"qwen-plus","mock":false,"milvus":"up","backend":"up","llmKeyConfigured":true}`；真实调用 DeepSeek 完成"追问 → 查科室/排班/HIS → 导诊卡 → 落库"全链路。
- 前端：`npm install` + `npm run build` 成功；代理/SSE 解析与后端契约字段一致。
- 端到端样例（SSE 关键事件）：
  ```
  event: tool_call  data: {"tool":"get_his_changes","args":{"date":"2026-12-21"}}
  event: tool_result data: {"tool":"list_schedules","count":4,"preview":"王强、赵敏、王强、赵敏"}
  event: triage     data: {"level":"elective","departmentId":3,"departmentName":"消化内科","redFlag":false,...}
  event: done       data: {"sessionKey":"...","modelUsed":"deepseek-chat","intent":"triage"}
  ```
- 危险信号（实测）：输入「我胸痛、呼吸困难、出冷汗」→ `triage.level=emergency` / `redFlag=true` / `done.intent=emergency`。
  这条**不依赖模型是否听话**：服务端命中关键词后会强制把级别升级为 `emergency`；即使模型没输出结构化结论、
  或者它给的科室（如「急诊科」）不在本轮科室白名单里，服务端也会补发一条急诊级 `triage` 并落库。

## 8. 单元测试

| 工程 | 命令 | 结果 |
|---|---|---|
| consult-agent | `cd consult-agent; .\.venv\Scripts\python.exe -m pytest -q` | **80 passed**（纯函数 / 工具失败分支 / 导诊白名单 / 危险信号升级 / 预约幂等 / SSE 事件顺序，禁真实网络与模型） |
| consult-server | `mvn -DskipTests package` + 手工 curl 验收 | 见第 7 节实测记录 |
| consult-vue | `npm run build` | 构建通过 |

详细用例说明见 [consult-agent/README.md](consult-agent/README.md)。

## 9. 注意与限制

- 模型 Key 仅放 `consult-agent/.env`（`DASHSCOPE_API_KEY` / `DEEPSEEK_API_KEY`），不要提交真实 Key；`llm_model.api_key` 在演示数据中留空。
  - `.env` 已在仓库根的 `.gitignore` 里排出，**不要**把真实 Key 写进 `data.sql` 或任何代码文件。
  - `llm_model.api_key` 留空不影响运行：Agent 读不到带 key 的模型配置时会自动回落到 `.env`（`_env_candidates`）。
- Milvus 向量检索需要 DashScope embedding Key；缺失时自动走 MySQL 关键词兜底（来源仍真实，`source.type` 会标成 `mysql_keyword_fallback` 以便前端区分降级）。
  - 未配置 embedding key 时 `knowledge_chunk` 一直是空的、`milvus_indexed` 全是 0，这是正常的降级状态，不是故障。
- 本机 8080/8001 被其他项目占用，因此默认端口为 8090/8010；如需还原为 8080/8001，改 `SERVER_PORT`、`.env` 的 `PORT`/`BACKEND_BASE_URL` 与 `sky.agent.base-url` 三处即可。
- 管理端"预约量趋势"数据来自 `GET /admin/appointment/page`（已实现）；若接口异常，前端显示"暂未查到"，不会造数。
- **生产部署必须注入三个环境变量**：`SKY_JWT_ADMIN_SECRET`、`SKY_JWT_USER_SECRET`、`SKY_INTERNAL_TOKEN`。
  `application.yml` 里它们**没有默认值**；本机演示值只写在 `application-dev.yml`（默认 profile=dev，所以本地直接启动仍然可用），生产不要带上该文件。
- 管理端角色鉴权：`admin` 才能调 `@RequireAdmin` 标注的接口（科室/医生/排班/停诊/知识库/模型/提示词/问诊记录/审计/预约），
  `doctor` 账号调用会得到 403。**旧 JWT 里没有 role claim，升级后需要重新登录一次。**
- SSE 端点（`/user/consult/stream`）的并发上限由 `consultStreamExecutor`（4 核 16 最大 64 队列）决定；用满时不会再阻塞 Tomcat 线程，
  而是立刻回一条 `event: error`「当前问诊并发已满，请稍后重试」+ `done`。
- 前端与后端有两套导诊字段名（`TriageRecordVO` 用 `recommendedXxx`，SSE 事件用 `departmentName/level`），
  前端统一走 `src/utils/format.js` 的 `normalizeTriage()`，**新增读取处请复用它**，不要直接取字段。
- 生产 nginx 反代 SSE 必须 `proxy_buffering off`、`gzip off`、`proxy_read_timeout ≥ 300s`，示例见 `consult-vue/nginx.conf.example`。

