# D3 可运行骨架技术自检记录

> 检查日期：2026-12-17（Asia/Shanghai）  
> 记录性质：项目组技术自检，不是教师验收签字，也不替代 M1/M2 正式验收。  
> 检查对象：D3 可运行骨架（现有未提交工作区，不改写 Git 历史）。

## 一、结论

**D3 技术自检通过，未发现需要修改产品代码或契约的缺陷。** 后端 27 个测试全部通过，前端类型检查与生产构建通过；用临时 H2 文件实际启动后端后，空库迁移、健康检查、三个演示账号登录与 `/auth/me`、401/403 权限控制、重启持久化及运行时 OpenAPI 路径数量均符合 D3 口径。`data/spm.mv.db` 的内容哈希在检查前后保持一致，自动化测试与冒烟均未污染开发数据文件。

## 二、检查环境

| 项目 | 实测版本／情况 |
|:---|:---|
| 操作系统 | Windows 11（版本 10.0.26300，amd64） |
| JDK | Oracle JDK `17.0.16`（Maven Wrapper 实际使用 `C:\Program Files\Java\jdk-17`；系统 PATH 上默认 `java.exe` 不是本次构建所用 JDK） |
| Maven | Maven Wrapper `3.9.9`（`backend/mvnw.cmd -version` 显示 Java 17.0.16） |
| Node.js / npm | `v22.22.0` / `10.9.4` |
| Spring Boot | `3.4.4`（启动日志 `Starting SpmApplication v0.1.0-SNAPSHOT` / `Spring Boot :: (v3.4.4)`） |
| H2 | `2.2.224`（`backend/pom.xml` 锁定；运行时日志 `jdbc:h2:... (H2 2.2)`） |
| 前端关键版本 | Vue `3.5.47`、Vite `6.4.6`、TypeScript `5.7.3`、Element Plus `2.9.11` |
| 测试用库 | 独立内存 H2 `jdbc:h2:mem:spm_test`（另含生产迁移隔离专用内存库），不使用 MySQL、不启动数据库容器 |

## 三、执行的检查与结果

### 3.1 后端自动化测试

在 `backend/` 目录执行：

```powershell
.\mvnw.cmd -version
.\mvnw.cmd test
```

结果：**BUILD SUCCESS，Tests run: 27, Failures: 0, Errors: 0, Skipped: 0**，总耗时约 13.76 s。按测试类汇总：

| 测试类 | 用例数 | 失败／错误／跳过 | 覆盖摘要 |
|:---|---:|:---:|:---|
| `AuthFlowIntegrationTest` | 19 | 0／0／0 | 三角色登录、`/me`、无令牌/畸形/过期令牌 401、错密码统一 401、角色 403、管理员探针、校验/坏 JSON/未知异常响应、演示账号 BCrypt 哈希 |
| `DatabaseConstraintIntegrationTest` | 2 | 0／0／0 | 19 张业务表、H2 CHECK 约束与人工批改/成绩发布状态约束 |
| `InfrastructureIntegrationTest` | 5 | 0／0／0 | 健康检查、运行时文档、测试库内存 H2、Flyway 空库到 v2 等 |
| `ProductionMigrationIsolationTest` | 1 | 0／0／0 | 生产迁移位置只到 v1、3 条角色字典、不写演示账号 |

测试日志明确显示 `jdbc:h2:mem:spm_test (H2 2.2)`；日志中的一次受控 `IllegalStateException` 堆栈来自“未预期异常不泄露 SQL/堆栈”的自动化用例，由测试控制器故意抛出，不是测试失败或产品缺陷。

### 3.2 前端类型检查与生产构建

在 `frontend/` 目录执行：

```powershell
npm run type-check
npm run build
```

- `npm run type-check`：`vue-tsc --noEmit`，退出码 0。
- `npm run build`：首次沿用系统临时目录时，esbuild 在删除系统 `%TEMP%\esbuild-...` 临时文件时报 `Access is denied`；按题目提示仅将本次进程的 `TEMP`/`TMP` 指向仓库 `.tmp/d3-temp` 后重跑，退出码 0，Vite `6.4.6` 转换 1499 个模块并在约 5.18 s 内生成 `frontend/dist/`。该问题属于本机系统临时目录权限，不是项目代码或构建配置缺陷；未把 `dist/`、缓存或日志纳入交付。

### 3.3 真实 H2 文件、登录纵切与重启持久化

先 `.\mvnw.cmd package -DskipTests` 生成可执行 JAR。检查时本机 `8080` 被无关进程 `ApplicationWebServer`（PID 13140）占用，未结束该进程；按约定将本次进程的 `SERVER_PORT` 设为 `18080`，并把 `SPM_DB_PATH` 指向 `.tmp/d3-self-check/runtime-py-20261217-162224-32ce88/smoke-h2/spm-smoke`（独立临时凭据和 JWT 占位密钥只通过该测试进程环境注入）。使用实际打包 JAR 启动、完全停止后，再用同一 H2 文件启动第二个新进程。

冒烟原始结果记录在本地忽略文件 `.tmp/d3-self-check/smoke-result.json`，关键结果如下：

| 检查项 | 首次启动（空文件库） | 第二次启动（同一 H2 文件） |
|:---|:---|:---|
| 启动与就绪 | 日志 `Starting SpmApplication`；健康检查 HTTP 200 `{"status":"UP"}`；从启动到健康可用 8678.1 ms | 新进程启动，健康检查 HTTP 200 `{"status":"UP"}`；就绪 8566.6 ms |
| Flyway | 空库自动执行：`Migrating schema "PUBLIC" to version "1 - init"`、`to version "2 - dev seed"`、`Successfully applied 2 migrations ... now at version v2` | `Schema "PUBLIC" is up to date. No migration necessary.`，没有重复建表/重复写种子 |
| 实际数据库 | 日志为 `jdbc:h2:file:.../.tmp/.../smoke-h2/spm-smoke (H2 2.2)`，不是内存库 | 同一路径；停止后临时数据库由 86,016 字节到运行中 90,112 字节，第二次正常停止后文件仍在 |
| `student01 / Student@123` | 登录 HTTP 200、`code=0`、`tokenType=Bearer`、`expiresIn=7200`；用户 id=3、`演示学员`、`["STUDENT"]`；`/auth/me` 同值 | 再次登录成功，仍为 id=3、`STUDENT` |
| `teacher01 / Teacher@123` | 登录与 `/me` 均成功；id=2、`演示教师`、`["TEACHER"]` | 再次登录成功，角色 `TEACHER` |
| `admin01 / Admin@123` | 登录与 `/me` 均成功；id=1、`演示管理员`、`["ADMIN"]` | 再次登录成功，角色 `ADMIN` |
| 错误配对 `student01 / Teacher@123` | HTTP 401、`code=40102`、`data=null`，证明 README 的账号—口令对应关系不是可互换的 | — |
| 未登录 `GET /api/v1/auth/me` | HTTP 401、`code=40101`、`message=未登录、登录已过期或令牌无效`、`data=null` | — |
| 方法级权限探针 `/api/v1/auth/admin/access-check` | 学员令牌 403／40301；教师令牌 403／40301；管理员令牌 200、`authorized=true`、`username=admin01` | — |
| 重启后的已签发令牌 | — | 首次进程签发的 `student01` 令牌在第二个进程访问 `/auth/me` 仍为 HTTP 200，返回同一真实用户 |

**演示账号核对**：根 README 三个演示账号为 `student01 / Student@123`、`teacher01 / Teacher@123`、`admin01 / Admin@123`；`V2__dev_seed.sql` 仅存三条 BCrypt 哈希，自动化测试以 `BCryptPasswordEncoder` 对这三个明文逐一匹配成功，实际文件库运行时也仅上述正确配对口令登录成功。因此 README 与实际种子一致；“`student01 / Teacher@123`”不是有效账号口令，实测返回 401。

### 3.4 运行时 OpenAPI 只含已实现认证接口

对第一个进程实际请求 `GET /v3/api-docs`：HTTP 200，`openapi=3.1.0`，标题 `SPM 后端已实现接口（D3 骨架）`，`paths` **恰好 3 条**：

| 路径 | 运行时方法 |
|:---|:---|
| `/api/v1/auth/login` | `post` |
| `/api/v1/auth/me` | `get` |
| `/api/v1/auth/admin/access-check` | `get` |

未出现课程、题库、组卷、测验、成绩或预览等 27 个 M1 待实现操作，也未把测试控制器暴露到运行时文档。设计契约 `docs/api/openapi-v1.yaml` 的 30 个操作与运行时实现 3 个操作的口径一致；Actuator 健康检查不列入业务 `paths`。

### 3.5 Git 忽略与数据隔离

- `git check-ignore -v` 实测忽略：`deploy/.env`（`.gitignore` 的 `.env` 规则）、`data/spm.mv.db`（`/data/`）、`.cache/tools`（`/.cache/`）、`.tmp/...`（`/.tmp/`）、`backend/target/`、`frontend/node_modules/`、`frontend/dist/`。
- `git status --ignored --short` 中 `deploy/.env`、`data/`、`.cache/`、`.tmp/`、`backend/target/`、`frontend/node_modules/`、`frontend/dist/` 均为 `!!` 忽略项，没有进入暂存区或交付索引。
- 检查前 `data/spm.mv.db`：139,264 字节，最后写入时间 `2026-12-17T07:51:25.3208037Z`，SHA-256 `5C7176FC3D70FBFE73C75257D06B710C0B740D5C9D20642997094AA86E7602DF`；自动化测试和临时库冒烟之后哈希仍完全相同。
- 工作区原有的未提交文档/代码改动、以及此前已有的周报文件删除状态均保持原样；未执行 `git reset`、`git checkout --hard`、提交、推送或历史改写。本次自检只新增本记录；D4 新增内容见预研报告与根文档索引。

## 四、清理与已知边界

1. 临时 H2 数据文件、临时日志与测试进程均在 `.tmp/`／独立进程内处理；冒烟结束已停止自己启动的 Java 进程，`18080` 无监听。检查结束时未留下本项目 Java 后端进程。
2. 本机 `8080` 占用仅作环境提示，不是项目缺陷；项目默认端口/代理目标未改，生产配置仍为 8080。
3. 前端构建使用项目内临时目录是绕过本机系统临时目录 ACL 的构建环境措施，没有修改产品代码或把 `.tmp` 加入交付。
4. D3 范围仍是认证纵切和公共底座；运行时只有 3 个认证操作，27 个 M1 操作、资源上传、转换服务、预览页面与 M1 业务功能没有实现，也未被本次自检声称为已实现。
5. 本次未做浏览器 UI 自动化或真实 Docker/Linux 部署验证；前端以类型检查、生产构建及现有路由/鉴权代码复核为准，认证纵切由真实 HTTP 请求验证。

