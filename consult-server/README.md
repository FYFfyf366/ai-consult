# consult-server（AI 智能问诊系统业务后端）

Spring Boot 2.7.3 + MyBatis（XML）+ MySQL 8，沿用 `sky-take-out` 的三模块结构与编码风格，Java 8 语法（`javax.*`）。

## 构建环境（JDK 17 / JDK 21 均可）

父 pom 显式固定了两个属性，不要删：

| 属性 | 值 | 为什么 |
| --- | --- | --- |
| `lombok.version` | `1.18.34` | spring-boot-starter-parent 2.7.3 默认给的是 **1.18.24**，它不支持 JDK 21 的 javac，注解处理阶段会直接崩：`java.lang.NoSuchFieldError: Class com.sun.tools.javac.tree.JCTree$JCImport does not have member field 'com.sun.tools.javac.tree.JCTree qualid'`。IDEA 把项目 SDK 设成 JDK 21（`.idea/misc.xml` 的 `ms-21`）时必然遇到，即使 `maven.compiler.target=1.8` 也没用——javac 用的是 21 的。1.18.30 起才支持 JDK 21。 |
| `maven.compiler.release` | `8` | 比只写 `source/target=1.8` 严格：同时锁死 Java 8 的 API 面，避免“IDE 用 JDK 21 编译通过、拿 JDK 17/8 运行才 `NoSuchMethodError`”。JDK 21 的 javac 仍支持 release 8。 |

> **改了 pom 之后必须在 IDEA 里点「Maven → 重新加载项目」**，否则 IDE 仍使用缓存里的旧版 lombok，报错不变。
> 命令行 `mvn -DskipTests package` 在 JDK 17 和 JDK 21 下都已实测通过，产出的字节码 major version = 52（Java 8）。

## 本地端口约定（重要）

为避免本机端口冲突，本工程使用以下本地约定，可用环境变量覆盖：

| 项 | 默认值 | 覆盖方式 | 说明 |
| --- | --- | --- | --- |
| 后端端口 | `8090` | `SERVER_PORT` | 8080 已被其他项目占用 |
| Agent 基址 | `http://127.0.0.1:8010` | `AGENT_BASE_URL` | 8001 已被其他项目占用 |
| 内部调用令牌 | `consult-internal-2026`（仅 dev profile） | `SKY_INTERNAL_TOKEN` | 请求头 `X-Internal-Token` |
| CORS 白名单 | `localhost/127.0.0.1:5173,5174,5181` | `SKY_CORS_ALLOWED_ORIGINS` | 逗号分隔 |

> **生产环境必须注入三个环境变量**：`SKY_JWT_ADMIN_SECRET`、`SKY_JWT_USER_SECRET`、`SKY_INTERNAL_TOKEN`。
> `application.yml` 里它们没有任何默认值（缺失即启动失败，这是刻意的）；本机演示值只写在
> `application-dev.yml`，而默认 `spring.profiles.active=dev`，所以本地直接启动照常可用。
> 数据库密码不在 `application-dev.yml` 里：通过环境变量 `SKY_DB_PASSWORD` 注入（本地启动前设置）。
> **部署时不要带上 `application-dev.yml`**（里面有本地演示用的 JWT 密钥与内部令牌）。

## 启动步骤

```powershell
# 0) 设置数据库密码（application-dev.yml 里是 ${SKY_DB_PASSWORD:}）
$env:SKY_DB_PASSWORD = '<你的 MySQL 密码>'

# 1) 建库 + 导数据（schema.sql 会 DROP/CREATE consult_db；以下在仓库根目录执行）
$mysql = 'mysql'   # 确保 mysql 客户端在 PATH 中，或写成你的完整路径
& $mysql -uroot "-p$env:SKY_DB_PASSWORD" --default-character-set=utf8mb4 -e "source consult-server/sky-server/src/main/resources/db/schema.sql"
& $mysql -uroot "-p$env:SKY_DB_PASSWORD" --default-character-set=utf8mb4 -e "source consult-server/sky-server/src/main/resources/db/data.sql"

# 1.5) 排班日期是导入那一刻用 CURDATE() 生成的，过几天会全部落到过去日期导致“今天没有号源”。
#      任何时候都可以执行下面这条刷新近 7 天排班（可反复执行，不会动已有预约）：
& $mysql -uroot "-p$env:SKY_DB_PASSWORD" --default-character-set=utf8mb4 -D consult_db `
    -e "source consult-server/sky-server/src/main/resources/db/refresh_schedule.sql"

# 2) 编译打包
$env:JAVA_HOME = '<你的 JDK 17 或 JDK 21 安装目录>'
cd consult-server
mvn -DskipTests package

# 3) 启动（默认 8090）
java -jar sky-server/target/sky-server-1.0-SNAPSHOT.jar
```

### 与 Agent 的连接

流式问诊用一个**独立的 OkHttp 客户端**（`AgentConfig#agentStreamOkHttpClient`），它的连接池容量是 0，
即每次都新建连接、用完即关。这不是洁癖：Agent 侧是 uvicorn，keep-alive 很短，而复用连接的客户端
一旦间隔超过 keep-alive 就会拿到被服务端静默关闭的陈旧连接，抛 `SocketException: 你的主机中的软件中止了一个已建立的连接`，
用户看到的是「Agent 当前不可达」——但 Agent 其实是好的。流式请求又不能重试（可能已经触发模型调用甚至下单），
所以从根上不复用连接。非流式调用（健康检查 / 重建索引 / 删除会话）走另一个客户端，开启连接级重试。

说明：Redis 依赖被保留，但**启动与业务逻辑不依赖 Redis**（不使用 Redis 存验证码/会话），本机未启动 Redis 也不影响运行。

## 默认账号

**员工（后台）**——密码统一 `123456`：

| 账号 | 姓名 | 角色 | 科室 |
| --- | --- | --- | --- |
| `admin` | 系统管理员 | `admin` | — |
| `doctor01` | 张伟 | `doctor` | 内科 |
| `doctor02` | 李静 | `doctor` | 内科 |
| `doctor03` | 王强 | `doctor` | 呼吸内科 |
| `doctor04` | 赵敏 | `doctor` | 呼吸内科 |
| `doctor05` | 陈立 | `doctor` | 消化内科 |
| `doctor06` | 刘洋 | `doctor` | 心内科 |
| `doctor07` | 孙鹏 | `doctor` | 骨科 |
| `doctor08` | 周慧 | `doctor` | 儿科 |
| `doctor09` | 吴丹 | `doctor` | 皮肤科 |
| `doctor10` | 郑浩 | `doctor` | 急诊科 |

> 每个医生一个账号，`doctorNN` ↔ `doctor.id = NN`，`doctor.employee_id` 双向对应。
> 账号由 `data.sql` 从 `doctor` 表派生（`INSERT ... SELECT`），以后加医生不用再手写账号。
> **存量库不想重导**时执行 `db/add_doctor_accounts.sql`（幂等、不 TRUNCATE、不丢问诊记录/预约），
> 它会把已存在账号的用户名规范成 `doctorNN` 并补齐缺失的账号。
> ⚠️ 王强的账号由 `doctor01` 变成了 `doctor03`（按医生 id 对齐）。

**患者（C 端）**：`13800000001`（张小明）、`13800000002`（李小红），密码同样 `123456`。

密码以加盐 MD5 存储：`md5("consult$" + 明文)`，明文 `123456` 对应 `f0ccb8c923fc40b2abf7f70dd7b6dfa0`。
`Md5Util.matches` 仍兼容历史无盐 MD5（`e10adc3949ba59abbe56e057f20f883e`），便于存量数据继续登录。

## 鉴权与权限口径

- 管理端：请求头 `token`（`/admin/**`，登录接口放行）；JWT 中带 `role`，带 `@RequireAdmin` 的接口只允许 `role=admin`
- 患者端：请求头 `authentication`（`/user/**`，登录/注册/公开科室医生排班查询放行）
- 内部接口：请求头 `X-Internal-Token`（`/internal/**`，仅由 `InternalTokenInterceptor` 校验，不走 JWT）

未通过校验返回 HTTP 401；管理端角色不足返回 HTTP 403（文案会写明当前角色，如
「该功能仅管理员（admin）可用，当前登录账号角色是 doctor」）。

### `@RequireAdmin` 的挂载范围（改动前一定要看这里）

| 控制器 | 是否 `@RequireAdmin` | 理由 |
| --- | --- | --- |
| `DepartmentController` / `DoctorController` | ✅ 类级 | 科室与医生档案属于组织结构管理 |
| `KnowledgeController` | ✅ 类级 | 知识库是全院内容，应由管理员维护 |
| `LlmModelController` / `PromptConfigController` | ✅ 类级 | 涉及密钥与全院提示词 |
| `AuditController` | ✅ 类级 | 审计日志仅管理员可查 |
| `ConsultationController` | ❌ 类级 / ✅ 仅 `POST /{sessionKey}/qa` | 医生要看问诊记录；**质检备注**是管理动作 |
| `ScheduleController` | ❌ | 医生要维护自己的出诊号源 |
| `HisChangeController` | ❌ | 报停诊/加号是医生日常动作 |
| `AppointmentController` | ❌ | 工作台与「我的出诊」都要看预约 |
| `OptionController`（新增） | ❌ | 只读下拉数据（医生/科室的 id+名称），任何员工都要用 |
| `EmployeeController` | ❌ | 只有 login / logout / me |

> 教训 1：一开始把 `@RequireAdmin` 挂到了**全部** admin 控制器上，导致 `doctor` 角色登录后
> 点任何菜单都是 403 —— 等于这个角色白给。权限要按「这个角色日常要干什么」来切，不是
> 「除了管理员都不许」。前端 `router/menus.js` 与 `router/index.js` 的 `requiresAdmin`
> 必须与上表保持一致。
>
> 教训 2：光把页面放开还不够——**页面内部还会去调管理员接口取下拉数据**。
> 工作台 / 排班号源 / HIS 停诊 原本都调 `GET /admin/department`、`GET /admin/doctor` 来填
> 医生与科室下拉，医生登录后这些调用 403：页面上会弹「该功能仅管理员可用」，而且医生姓名
> 全部退化成「医生#7」（因为列表为空，回显查不到名字）。
> 所以加了只读的 `GET /admin/option/doctors`、`GET /admin/option/departments`
> （只返回 `id / name / departmentId / departmentName`，不含简介/擅长/状态等管理字段），
> 任何员工角色都能调；这三个页面统一改用它。
> **以后再加「医生也能用」的页面时，取下拉数据请用 `/admin/option/*`，不要用 `/admin/doctor`、
> `/admin/department`。**

### 按角色隐藏 UI

前端不只是挡路由，管理员专属的**控件**也按角色隐藏，避免「点下去才 403」：

- 侧边栏菜单：`router/menus.js` 的 `requiresAdmin` → `AdminLayout.vue` 过滤
- 路由：`router/index.js` 的 `meta.requiresAdmin` → 守卫拦回 `/dashboard`
- 页面内控件：问诊记录页的**质检备注输入区**用 `v-if="isAdmin"`（取自 `stores/user.js` 的 `isAdmin`），
  医生看不到这块，只显示一行「仅管理员（admin）可填写质检备注」

## 接口文档

启动后访问 `http://127.0.0.1:8090/doc.html`（Knife4j，分组：管理端 / 患者端 / Agent内部）。

## 数据来源与“非固定答案”说明

- 科室、医生、排班、号源、HIS 停诊/加号、患者档案全部来自 MySQL 实时查询，不存在任何硬编码的“症状→科室/医生”映射。
- 导诊结论由 Agent（FastAPI + LangChain/LangGraph）基于当前会话、工具返回与知识检索生成；本服务只负责取数、事务与消息落库。
- 变更数据库（如把某排班 `remaining_quota` 改为 0、或插入一条 `his_schedule_change` 停诊记录）后，Agent 的同一问题回答会随之变化，可用于验收。
- 助手消息落库 `intent / tool_calls_json / retrieved_sources_json / model_used`，导诊结果落库 `triage_record`，均可追溯。
- **落库规则**：① 前端中断/超时（回答被截断）时不写助手消息与导诊记录；② 本轮完全没有回答文本、
  只有 `error` 事件时也不写助手消息（错误提示是运维文案，不能当成助手结论进病史，否则还会被
  checkpoint 回灌给模型）。三处写入（助手消息 + `triage_record` + 会话状态）由 `ConsultationPersistService`
  在**单个事务**里完成，任一步失败整批回滚并 `log.error("【需要告警】…")`，不再静默吞掉。
- **号源并发**：取消预约用 CAS（`update appointment set status=? where id=? and status=?`），
  只有影响行数为 1 的那次才回补 `remaining_quota`，避免并发重复取消把号源刷高；
  同一患者对同一排班只允许一个 `booked` 预约；过期排班（`work_date < CURDATE()`）不可预约。
- **并发控制**：同一 `sessionKey` 的流式处理按会话加锁串行化；SSE 线程池用 `AbortPolicy`，
  饱和时立刻回 `event: error`「当前问诊并发已满，请稍后重试」+ `done`（不再把耗时读流任务丢回 Tomcat 线程）。
- **LIKE 查询**：所有关键字查询都经 `SqlUtil.escapeLike` 转义 `%` `_` 并在 XML 里加 `escape '!'`，
  用户输入的 `%` 不会变成通配符。

## 目录结构

```
pom.xml                 # 父 pom（modules: sky-common / sky-pojo / sky-server）
sky-common/             # Result、PageResult、常量、JWT、异常、BaseContext、@AutoFill、配置属性
sky-pojo/               # entity / dto / vo
sky-server/
  src/main/java/com/sky/controller/admin|user|internal
  src/main/java/com/sky/service|service/impl
  src/main/java/com/sky/mapper
  src/main/java/com/sky/config|interceptor|aspect|handler|agent
  src/main/resources/mapper/*.xml
  src/main/resources/db/schema.sql              # 15 张表
  src/main/resources/db/data.sql                # 演示数据（可重复执行；医生账号由 doctor 表派生）
  src/main/resources/db/refresh_schedule.sql    # 补齐近 7 天排班（排班日期过期时用，幂等）
  src/main/resources/db/add_doctor_accounts.sql # 给每个医生补员工账号（幂等、不清表）
```
