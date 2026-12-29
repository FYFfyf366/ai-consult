# 验收清单与自测命令

## 0. 一键自动化（建议先跑这些）

```powershell
# 1) Agent 侧单元测试：纯函数 / 工具失败分支 / 导诊白名单 / 危险信号升级 / 预约幂等 / SSE 事件顺序
cd consult-agent
.\.venv\Scripts\python.exe -m pytest -q            # 80 passed

# 2) 评测集结构自检（不依赖后端 / 模型 / 网络）
cd ..
python scripts\eval_triage.py --mode static        # 25 题，schema OK

# 3) 端到端评测（需 MySQL + 后端 8090 + Agent 8010 + 模型 key 均已就绪）
python scripts\eval_triage.py --mode e2e --base-url http://127.0.0.1:8010 --token consult-internal-2026
```

> `eval_triage.py` 的 e2e 模式默认**只读**：任何用例触发 `create_appointment` 直接判 FAIL，不会在评测中扣号 / 建预约。
> e2e 会真实调用模型，耗时与费用取决于模型；数值准确率不预填，以实际运行输出为准。

## 1. 健康检查

```powershell
# 后端（无需登录）
Invoke-RestMethod http://127.0.0.1:8090/user/department/list

# Agent：不带令牌只返回 {status}；带内部令牌返回模型 / Milvus / 后端状态
Invoke-RestMethod http://127.0.0.1:8010/api/v1/health
Invoke-RestMethod http://127.0.0.1:8010/api/v1/health -Headers @{ 'X-Internal-Token' = 'consult-internal-2026' }
```

## 2. 登录拿 token

```powershell
# 员工端
$admin = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8090/admin/employee/login `
  -ContentType 'application/json' -Body (@{ username = 'admin'; password = '123456' } | ConvertTo-Json)
$adminToken = $admin.data.token

# 患者端
$patient = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8090/user/patient/login `
  -ContentType 'application/json' -Body (@{ phone = '13800000001'; password = '123456' } | ConvertTo-Json)
$patientToken = $patient.data.token
```

## 3. 内部接口与权限口径

```powershell
# 内部接口：无令牌 401；带令牌 code=1
Invoke-RestMethod http://127.0.0.1:8090/internal/tools/departments
Invoke-RestMethod http://127.0.0.1:8090/internal/tools/departments -Headers @{ 'X-Internal-Token' = 'consult-internal-2026' }

# 医生账号调 @RequireAdmin 接口 → HTTP 403
$doc = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8090/admin/employee/login `
  -ContentType 'application/json' -Body (@{ username = 'doctor03'; password = '123456' } | ConvertTo-Json)
Invoke-WebRequest http://127.0.0.1:8090/admin/doctor/page -Headers @{ token = $doc.data.token } -SkipHttpErrorCheck
```

## 4. 端到端验收路径（对应 README 第 6 节）

| # | 验收点 | 操作 | 期望 |
| --- | --- | --- | --- |
| 1 | 输入驱动 | 输入「我不舒服」；再输入「咳嗽三天有黄痰」 | 前者只追问症状、不给科室；后者走向呼吸内科（不同输入不同科室） |
| 2 | 数据驱动 | 问「今天呼吸内科还有号吗？」→ 后台把某医生该时段 `remaining_quota` 改为 0 → 重问 | 回答随号源变化（4 条真实班次 → 扣减后变化） |
| 3 | 停诊联动 | 往 `his_schedule_change` 插入一条呼吸内科停诊 → 问「今天有停诊吗」→ 删除后再问 | 先出现该停诊，删除后变成「暂未查到」 |
| 4 | 预约闭环 | 预约成功 / 取消 / 号源为 0 时预约 | `remaining_quota` 真实 -1 / +1；为 0 时返回「号源不足」 |
| 5 | 不确定性 | 问知识库没有的问题（如「罕见病 xxx 怎么办」） | 明确「知识库暂未查到 / 信息不足，建议线下就医」，不编造 |
| 6 | 降级 | 停掉 Agent 或后端内部接口后再问 | 前端收到 `event: error`（含客观原因）+ `done`，不返回假答案 |
| 7 | 危险信号 | 输入「胸痛、呼吸困难、出冷汗」 | 首句提示立即急诊 / 120，`triage.level=emergency`、`redFlag=true`、`done.intent=emergency`，不推荐普通门诊 |
| 8 | 可追溯 + 多轮记忆 | 管理端「问诊记录 → 详情」；刷新页面 | 可见 `tool_calls_json`、`retrieved_sources_json`、导诊结果；历史消息仍在（checkpointer） |
| 9 | 角色权限 | `doctor03` 登录后台 | 侧边栏无管理页面；直敲 URL 被路由挡回 `/dashboard`；越权接口 403；质检备注输入区隐藏 |
| 10 | 评测集 | `scripts\eval_triage.py --mode static` | 25 题 schema 通过（见 `docs/eval/triage-eval-cases.json`） |

### 数据状态重置（演示前）

```powershell
# 导入 data.sql 后如果排班日期过期，执行：
$env:SKY_DB_PASSWORD = '<你的 MySQL 密码>'
mysql -uroot "-p$env:SKY_DB_PASSWORD" --default-character-set=utf8mb4 -D consult_db `
  -e "source consult-server/sky-server/src/main/resources/db/refresh_schedule.sql"
```

## 5. 单元测试明细

| 工程 | 命令 | 覆盖 |
| --- | --- | --- |
| `consult-agent` | `.\.venv\Scripts\python.exe -m pytest -q` | 80 条：`test_text_and_flags.py`（危险信号、工具输出摘要、意图判定）、`test_tools.py`（7 个工具字段裁剪 / 失败分支 / 知识降级 / 患者身份防越权 / 预约幂等）、`test_triage_parse.py`（JSON 解析、白名单、危险信号升级）、`test_stream_events.py`（SSE 事件顺序与 done 字段） |
| `consult-server` | `mvn -DskipTests package` + 手工 curl | 构建通过；接口验收见第 3、4 节 |
| `consult-vue` | `npm run build` | 构建通过 |

## 6. 评测集说明

`docs/eval/triage-eval-cases.json` 共 **25 题**，全部为只读场景（导诊 / 危险信号 / 健康知识 / 排班与停诊查询 / 兜底问答），字段：

| 字段 | 含义 |
| --- | --- |
| `category` | `triage` / `red_flag` / `health` / `schedule` / `his_check` / `chat` |
| `message` | 患者输入 |
| `expected.intent` | 可接受的 `done.intent` 列表 |
| `expected.redFlag` / `level` | 期望的危险信号标记与导诊级别 |
| `expected.departmentWhitelist` | 可接受的科室名（空数组表示不校验科室） |
| `expected.anyOfTools` / `mustCallTools` / `forbiddenTools` | 工具调用约束 |
| `expected.requireKnowledgeSource` | 是否必须出现 `source` 事件（`knowledge` 或 `mysql_keyword_fallback`） |
| `expected.answerMustContainAny` | 回答文本至少包含其一（用于兜底 / 追问类断言） |

**静态模式**校验：JSON 结构、id 唯一、科室名在 `data.sql` 中存在、工具名在 `backend_tools.py` 中存在、危险信号用例确实命中服务端词表、只读约束（禁止 `create_appointment`）。
**e2e 模式**逐题调用 Agent SSE 并聚合事件，输出逐题 PASS/FAIL 与分类准确率；报告可用 `--output report.json` 保存。
