# AI 智能问诊系统 接口契约（三层共用）

实现必须遵守本文的字段名与语义；完整接口清单以启动后的 Knife4j 文档 `http://127.0.0.1:8090/doc.html` 为准。

## 0. 全局约定

- **响应包**：`{"code": 1, "msg": null, "data": ...}`；失败时 `code != 1`，`msg` 为可读原因。业务码与 HTTP 状态码分工见下。
- **分页**：`{"total": n, "records": [...]}`。
- **鉴权通道**（互不混用）：

| 通道 | 路径前缀 | Header | 说明 |
| --- | --- | --- | --- |
| 员工端 | `/admin/**` | `token` | JWT；登录接口放行；JWT 带 `role`（`admin` / `doctor`） |
| 患者端 | `/user/**` | `authentication` | JWT；登录 / 注册 / 公开查询接口放行 |
| 内部接口 | `/internal/**` | `X-Internal-Token` | 仅由 `InternalTokenInterceptor` 校验，不走 JWT |
| Agent 服务 | `/api/v1/**` | `X-Internal-Token` | 除 `/api/v1/health` 外均需校验 |

- **HTTP 状态语义**：未通过登录校验 → 401；管理端角色不足 → 403（文案写明当前角色，如「该功能仅管理员（admin）可用，当前登录账号角色是 doctor」）；参数/业务校验失败 → 400 或 `code != 1`。

### 0.1 环境变量

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `SERVER_PORT` | `8090` | 后端端口（8080 被其他项目占用） |
| `AGENT_BASE_URL` | `http://127.0.0.1:8010` | 后端调 Agent 的基址 |
| `SKY_DB_PASSWORD` | 无 | MySQL 密码，`application-dev.yml` 通过 `${SKY_DB_PASSWORD:}` 读取 |
| `SKY_JWT_ADMIN_SECRET` / `SKY_JWT_USER_SECRET` | 无（生产必填） | `application.yml` 无默认值；dev profile 有本地演示值 |
| `SKY_INTERNAL_TOKEN` | 无（生产必填） | 后端 ↔ Agent 内部令牌，需与 Agent `.env` 的 `INTERNAL_TOKEN` 一致 |
| `SKY_CORS_ALLOWED_ORIGINS` | 本机 5173/5174/5181 | 逗号分隔 |

### 0.2 初始账号

- 员工（后台）：`admin`（管理员）、`doctor01`~`doctor10`（医生，账号编号 ↔ `doctor.id`），密码统一 `123456`。
- 患者：`13800000001`（张小明）、`13800000002`（李小红），密码 `123456`。
- 密码存储：加盐 MD5 `md5("consult$" + 明文)`；`Md5Util.matches` 兼容历史无盐 MD5。

## 1. 患者端 `/user/**`

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/user/patient/login` | `{phone, password}` → token + 患者信息 |
| POST | `/user/patient/register` | 注册 |
| GET | `/user/patient/me` | 当前患者档案 |
| PUT | `/user/patient/profile` | 更新档案 |
| GET | `/user/department/list` | 科室列表（公开） |
| GET | `/user/doctor/list` | 医生列表（公开） |
| GET | `/user/schedule/list` | 排班号源查询（公开） |
| GET | `/user/his-change/list` | 停诊/加号查询（公开） |
| GET | `/user/consult/session/list` | 我的问诊会话 |
| POST | `/user/consult/session` | 新建会话 → `sessionKey` |
| DELETE | `/user/consult/session/{sessionKey}` | 删除会话 |
| GET | `/user/consult/session/{sessionKey}/messages` | 会话消息 |
| GET | `/user/consult/session/{sessionKey}/triage` | 导诊结果 |
| POST | `/user/consult/stream` | **问诊主链路，SSE**（见第 5 节） |
| POST | `/user/appointment` | 预约挂号（事务扣号，幂等） |
| GET | `/user/appointment/list` | 我的预约 |
| POST | `/user/appointment/{id}/cancel` | 取消预约（CAS 回补号源） |

## 2. 管理端 `/admin/**`

| 控制器 | 路径 | 权限 | 主要接口 |
| --- | --- | --- | --- |
| `EmployeeController` | `/admin/employee` | 登录放行 | `POST /login`、`POST /logout`、`GET /me` |
| `DepartmentController` | `/admin/department` | `@RequireAdmin` 类级 | 列表 / 分页 / 新增 / 修改 / 删除 / 状态 |
| `DoctorController` | `/admin/doctor` | `@RequireAdmin` 类级 | 列表 / 分页 / 增删改 |
| `ScheduleController` | `/admin/schedule` | 任何员工 | 列表 / 分页 / 增删改 / 批量 |
| `HisChangeController` | `/admin/his-change` | 任何员工 | 列表 / 分页 / 增删改 |
| `AppointmentController` | `/admin/appointment` | 任何员工 | 分页查询（工作台趋势数据来源） |
| `ConsultationController` | `/admin/consultation` | 查看任何员工；`POST /{sessionKey}/qa` 仅 admin | 分页 / 详情（含 `tool_calls_json`、`retrieved_sources_json`）/ 质检备注 |
| `KnowledgeController` | `/admin/knowledge` | `@RequireAdmin` 类级 | 文档增删改查 / 发布 / 重建索引 |
| `LlmModelController` | `/admin/llm-model` | `@RequireAdmin` 类级 | 模型配置增删改查 / 连通性测试 |
| `PromptConfigController` | `/admin/prompt-config` | `@RequireAdmin` 类级 | 提示词查询 / 修改 |
| `AuditController` | `/admin/audit` | `@RequireAdmin` 类级 | 审计日志分页 |
| `OptionController` | `/admin/option` | 任何员工 | `GET /doctors`、`GET /departments`（只读下拉，只返回 id + 名称） |

> 权限表必须与前端 `router/menus.js`、`router/index.js` 的 `requiresAdmin` 保持一致。

## 3. 内部接口 `/internal/tools/**`（Agent 专用）

统一需要 `X-Internal-Token`，响应仍为 `{"code":1,"msg":null,"data":...}`，Agent 只取 `data`。

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/internal/tools/departments` | 科室（可按 keyword 过滤） |
| GET | `/internal/tools/doctors` | 医生（按科室 / keyword） |
| GET | `/internal/tools/schedules` | 排班与号源（按日期 / 科室 / 医生） |
| GET | `/internal/tools/his-changes` | 停诊 / 加号 |
| GET | `/internal/tools/patients/{id}` | 患者档案（姓名脱敏后给模型） |
| POST | `/internal/tools/appointments` | 预约下单（Agent 侧已做幂等） |
| GET | `/internal/tools/knowledge/search` | MySQL 关键词检索（Milvus 降级路径） |
| GET | `/internal/tools/knowledge/docs` | 已发布知识文档（重建索引用） |
| POST | `/internal/tools/triage-records` | 回写导诊记录（按会话+科室+级别+理由去重） |
| GET | `/internal/tools/models` | 可用模型配置 |
| GET | `/internal/tools/prompts` | 提示词（`key=consult_system`） |
| POST | `/internal/tools/audit` | 写审计日志 |

## 4. Agent 服务接口（`:8010`）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/v1/health` | 不带令牌只返回 `{status}`；带 `X-Internal-Token` 返回 `{status, model, mock, milvus, backend, llmKeyConfigured}` |
| POST | `/api/v1/consult/stream` | `{sessionKey, patientId, message}` → SSE，需 `X-Internal-Token` |
| GET | `/api/v1/consult/messages?thread_id=` | 从 checkpointer 读历史 |
| DELETE | `/api/v1/consult/messages?thread_id=` | 删除该 thread |
| POST | `/api/v1/knowledge/reindex` | 重建 Milvus 索引（单飞，进行中再调返回 409） |

## 5. 问诊 SSE 协议

`POST /user/consult/stream`（后端）→ `POST /api/v1/consult/stream`（Agent），事件原样转发。
响应 `Content-Type: text/event-stream;charset=UTF-8`，帧格式：

```
event: token
data: {"text":"..."}
```

| 事件 | data 关键字段 | 说明 |
| --- | --- | --- |
| `token` | `text` | 增量文本 |
| `step` | `step`, `detail` | 阶段提示 |
| `tool_call` | `tool`, `args` | 模型调用工具 |
| `tool_result` | `tool`, `count`, `preview` | 工具结果摘要（已脱敏） |
| `triage` | `level`, `departmentId`, `departmentName`, `redFlag`, `reason`, `sources` | 导诊结论；`level` ∈ `emergency / urgent / elective` |
| `source` | `type`, `title`, `chunk` | 知识来源；`type`：`knowledge`（向量命中）或 `mysql_keyword_fallback`（关键词兜底） |
| `done` | `sessionKey`, `modelUsed`, `intent`, `mock` | **每条流必以 `done` 收尾** |
| `error` | `message` | 可读错误；之后仍补发 `done` |

- `done.intent` 取值：`triage / health / booking / his_check / chat / emergency`。
- 危险信号命中时 `triage.level=emergency`、`redFlag=true`、`done.intent=emergency`，且由服务端强制保证，不依赖模型输出。
- 前端按 `done` 收尾；中断/超时或只有 `error` 的轮次不落助手消息。

## 6. 数据可追溯字段

- 助手消息：`intent`、`tool_calls_json`、`retrieved_sources_json`、`model_used`。
- 导诊记录 `triage_record`：`sessionKey`、`patientId`、`departmentId`、`level`、`redFlag`、`reason`、`symptoms`。
- 管理端「问诊记录 → 详情」可见上述字段；`triage` 事件与 Agent 回写两路提交按「会话 + 科室 + 级别 + 理由」去重。
