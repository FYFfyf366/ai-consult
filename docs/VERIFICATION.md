# 实测验证记录

## 1. 本次复核（2026-12-29）

环境：Windows + Python 3.13.9（`consult-agent/.venv`）。

| 验证项 | 命令 | 结果 |
| --- | --- | --- |
| Agent 单元测试 | `cd consult-agent; .\.venv\Scripts\python.exe -m pytest -q` | **80 passed**（23.23s） |
| 评测集静态自检 | `python scripts\eval_triage.py --mode static` | 见下方「评测集自检输出」 |
| 仓库外泄扫描 | 密码 / 本机绝对路径 / `.env` / `INTERVIEW.md` | 文档与配置已清零；`INTERVIEW.md` 已加入 `.gitignore`，`.env` 被忽略 |

### 评测集自检输出

```text
[OK] 25 cases schema OK | chat 3 / health 6 / his_check 2 / red_flag 4 / schedule 2 / triage 8
     科室 8 个、工具 7 个、危险信号词 12 个
```

校验内容：id 唯一、category 合法、科室名存在于 `data.sql` 的 8 个科室、工具名存在于 `backend_tools.py` 的 7 个 `@tool`、危险信号用例与 `_RED_FLAG_WORDS` 词表一致、所有用例禁止调用 `create_appointment`。

## 2. 此前本机实测记录（整理自 README 第 7 节，2026-12）

以下为本机真实环境跑过的结果，未在本次复核中重跑（需要 MySQL / Milvus / 模型 key）：

| 验证项 | 结果 |
| --- | --- |
| 后端构建 | `mvn package` BUILD SUCCESS；8090 启动 |
| 后端接口 | `/user/department/list`、员工 / 患者登录、管理端分页、`/internal/tools/*`（含 `prompts`）均 `code=1`；内部接口无 token → 401；医生账号访问 `@RequireAdmin` → 403 |
| Agent 运行环境 | langchain 1.7.1 / langgraph 1.3.5；health（带内部令牌）返回 `{"status":"ok","model":"qwen-plus","mock":false,"milvus":"up","backend":"up","llmKeyConfigured":true}` |
| 真实模型全链路 | 调用 DeepSeek 完成「追问 → 查科室 / 排班 / HIS → 导诊卡 → 落库」；SSE 关键事件：`tool_call(get_his_changes)` → `tool_result(list_schedules,count=4)` → `triage(消化内科,elective)` → `done(intent=triage)` |
| 危险信号 | 输入「我胸痛、呼吸困难、出冷汗」→ `triage.level=emergency` / `redFlag=true` / `done.intent=emergency`；不依赖模型是否遵从 |
| 前端 | `npm install` + `npm run build` 成功；代理 / SSE 解析与后端契约字段一致 |

## 3. 本轮未验证项（如实标注）

| 项目 | 原因 |
| --- | --- |
| `scripts/eval_triage.py --mode e2e` 端到端准确率 | 需要同时启动 MySQL、后端 8090、Agent 8010 并配置真实模型 key；本轮未运行，因此不预填任何准确率数字 |
| `mvn -DskipTests package` / `npm run build` 复跑 | 本轮只做代码外整理，未重跑构建；上一次成功记录见第 2 节 |
| 改库联调（号源 / 停诊） | 同上，验收步骤见 `docs/ACCEPTANCE.md` 第 4 节 |

## 4. 已修掉的文档 / 仓库层问题

1. `application-dev.yml` 与 README 中的真实 MySQL 密码 → 环境变量 `${SKY_DB_PASSWORD:}`；文档改为占位说明。
2. README / 子 README / SQL 注释中的本机绝对路径（`D:\Word\...`、`C:\Program Files\...`）→ 相对路径或 PATH 中的命令。
3. `INTERVIEW.md`（面试材料）从未入库：已加入 `.gitignore`，`git add -A` 不会带上它。
4. 补齐 `docs/`（架构 / 接口契约 / 验收 / 实测）与 25 题导诊评测集 + 评测脚本。
