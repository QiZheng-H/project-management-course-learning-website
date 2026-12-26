# backend · 后端工程

> **状态：D3 可运行骨架已初始化；2026-12-26 新增学员自助注册 API（M1 开工前落实项）。** 已落地 Spring Boot 3 模块化单体、H2 2.x 嵌入式文件数据库、Flyway 表结构与 dev 演示种子、统一响应与全局异常、Spring Security 6 + JWT + BCrypt 的真实登录鉴权纵切、方法级权限、SpringDoc、Actuator 与 MockMvc 自动化测试。课程、题库/组卷、测验、批改与成绩等业务代码尚未实现，只有预留包边界，不注册假接口。

## 已落地内容

| 能力 | 实际实现 |
|:---|:---|
| 运行与依赖 | Java 17、Spring Boot `3.4.4`、Maven Wrapper `3.9.9`、MyBatis-Plus `3.5.11`（含分页插件）、H2 `2.2.224`、Flyway `10.20.1`（由 Spring Boot 管理）、Spring Security 6.4.x、JJWT `0.12.6`、SpringDoc `2.8.6`、Actuator、JUnit 5 / MockMvc |
| 数据库 | dev：H2 文件库默认落点 `仓库根目录/data/spm.mv.db`；test：独立内存 `jdbc:h2:mem:spm_test`；不依赖 MySQL、外部数据库或 Docker |
| 迁移 | `db/migration/V1__init.sql` 建 19 张业务表并写角色字典；`db/dev/V2__dev_seed.sql` 仅在 dev/test 写入 `student01`、`teacher01`、`admin01`（只存 BCrypt 哈希） |
| 认证 | `POST /api/v1/auth/register` 公开学员自助注册（201，BCrypt 哈希、固定 `STUDENT`、不自动登录）；`POST /api/v1/auth/login` 校验 BCrypt 哈希并签发 JWT；`GET /api/v1/auth/me` 每次回查数据库；令牌缺失、无效、过期、账号禁用返回 401 |
| 授权 | `@EnableMethodSecurity` + `@PreAuthorize("hasRole('ADMIN')")`；`GET /api/v1/auth/admin/access-check` 为 D3 权限探针，学员/教师访问返回 403，管理员返回真实身份 |
| 统一响应与异常 | `ApiResponse{code,message,data}`；400/401/403/404/405/409/415/422/500 对应非零业务码；错误响应不回显堆栈、SQL、表结构或内部异常，未预期异常只记录带请求 ID 的服务端日志 |
| 工程配置 | 参数校验、MyBatis-Plus 分页（`DbType.H2`）、审计自动填充、Actuator 健康检查、SpringDoc Swagger（扫描整个应用控制器）、Mapper 通过 `@MapperScan(basePackages = "com.spm", annotationClass = Mapper.class)` 扫描、请求 ID 与日志格式、`application-dev.yml` / `application-prod.yml` |

> 本轮未引入 EasyExcel、LibreOffice、资源上传或文件预览依赖；它们属于 M1 导入或 M2 能力，需在对应业务编码时按技术路线接入。

## 当前已实现接口（也是运行时 Swagger 展示的全部接口）

| 方法 | 路径 | 权限 | 说明 |
|:---|:---|:---|:---|
| `POST` | `/api/v1/auth/register` | 公开 | 学员自助注册：请求 `username/password/displayName`；用户名以字母开头、4–32 位字母/数字/下划线（保存转小写），密码 8–64 位可见 ASCII 且含字母与数字、不允许空白，展示名去首尾空白后 1–100 字符；返回 201 与安全用户信息（`id/username/displayName/roles`，不含 token/密码），固定角色 `STUDENT`，重复用户名（忽略大小写）409 / 40901，参数错误 400 / 40001 |
| `POST` | `/api/v1/auth/login` | 公开 | 用户名/密码登录，返回 JWT、类型、有效秒数与含角色的用户信息 |
| `GET` | `/api/v1/auth/me` | 任意已登录角色 | 返回真实用户名、展示名、角色；未登录/无效令牌 401 |
| `GET` | `/api/v1/auth/admin/access-check` | `ADMIN` | D3 方法级权限探针；学员、教师已登录访问返回 403 |
| `GET` | `/actuator/health` | 公开 | Actuator 健康检查，返回 `{"status":"UP"}`；不经过 `/api/v1`，不属于统一业务响应体 |

- Swagger UI：`http://localhost:8080/swagger-ui.html`（或 `/swagger-ui/index.html`）；OpenAPI JSON：`http://localhost:8080/v3/api-docs`。
- 运行时已实现的 4 个认证业务操作由 `AuthController` 提供并出现在 Swagger；契约中的课程、题库、组卷、测验、批改、成绩等 **27 个操作均为 M1 待实现**，不在运行时 Swagger 出现，详见 [OpenAPI v1](../docs/api/openapi-v1.yaml) 与 [API 说明](../docs/api/README.md)。

## 实际包结构

```text
backend/src/main/java/com/spm/
├── SpmApplication.java
├── common/
│   ├── api/ApiResponse.java、PageResponse.java
│   └── exception/ErrorCode.java、BusinessException.java、GlobalExceptionHandler.java
├── config/
│   ├── DatabaseConfig.java、DatabasePathResolver.java
│   ├── JwtProperties.java、SecurityConfig.java
│   ├── MybatisPlusConfig.java、OpenApiConfig.java、RequestIdFilter.java
├── auth/
│   ├── controller/AuthController.java
│   ├── dto/RegisterRequest.java、LoginRequest.java、LoginResponse.java、UserInfoResponse.java、AccessCheckResponse.java
│   ├── security/UserPrincipal.java、JwtAuthenticationFilter.java、
│   │            RestAuthenticationEntryPoint.java、RestAccessDeniedHandler.java、SecurityErrorWriter.java
│   └── service/AuthService.java、JwtService.java  # AuthService.register 编排用户创建并返回安全用户信息
├── user/
│   ├── entity/SysUser.java、SysRole.java
│   ├── mapper/SysUserMapper.java、SysRoleMapper.java、SysUserRoleMapper.java
│   └── service/UserAccountService.java、UserAccountServiceImpl.java  # registerStudent 负责 BCrypt、小写化与事务内写入用户/角色关联
├── course/package-info.java       # M1 预留，仅边界说明
├── resource/package-info.java     # M2 预留
├── exam/package-info.java         # M1 预留
├── grade/package-info.java        # M1 预留
└── preview/package-info.java      # M2 预留
```

资源文件：

```text
backend/src/main/resources/
├── application.yml            # 公共配置、默认 dev profile、日志、SpringDoc、Actuator
├── application-dev.yml        # 读取可选 deploy/.env；Flyway 加 db/dev；不硬编码密钥
├── application-prod.yml       # 只加载共享迁移，不加载演示账号；参数全部由环境注入
├── db/migration/V1__init.sql  # 19 张核心表、约束、索引、角色字典
└── db/dev/V2__dev_seed.sql    # 仅 dev/test 的 BCrypt 演示账号与角色关联

backend/src/test/
├── java/com/spm/auth/AuthFlowIntegrationTest.java、RegistrationIntegrationTest.java
├── java/com/spm/InfrastructureIntegrationTest.java
├── java/com/spm/support/TestExceptionController.java
└── resources/application-test.yml、mockito-extensions/org.mockito.plugins.MockMaker
```

## 启动与测试

完整步骤、演示账号与验证方法见[根 README 快速开始](../README.md#快速开始)。简述：

```powershell
# 仓库根目录：准备仅本地使用的 deploy/.env（已被忽略）
Copy-Item deploy\.env.example deploy\.env
Set-Location backend
.\mvnw.cmd spring-boot:run
```

通用命令（Linux／macOS）：

```bash
cp deploy/.env.example deploy/.env
cd backend
sh ./mvnw spring-boot:run
```

运行测试（测试 profile 使用独立内存 H2，不读写开发数据文件）：

```powershell
Set-Location backend
.\mvnw.cmd test
```

通用命令：

```bash
cd backend
sh ./mvnw test
```

测试覆盖（共 33 个测试方法/参数化用例，`./mvnw test` 2026-12-26 全量通过）：D3 的 27 个用例继续覆盖三个演示账号登录成功与角色、BCrypt 哈希存储、密码错误/未知用户统一 401、`/auth/me` 无令牌/畸形令牌/过期令牌 401、学员和教师访问管理员探针 403、管理员通过、参数校验 400、坏 JSON 400、业务 404、未匹配路由 404、未预期异常 500 且不含 SQL/堆栈、健康检查公开、运行时 OpenAPI 仅含已实现接口、Swagger UI 可访问、测试库为无 MySQL 模式的内存 H2、Flyway 在空内存库应用到版本 2。`DatabaseConstraintIntegrationTest` 验证 H2 上恰好存在 19 张业务表与 `flyway_schema_history`、CHECK 约束拒绝非法成绩状态与合法状态迁移；`ProductionMigrationIsolationTest` 验证生产迁移隔离。新增 `RegistrationIntegrationTest` 6 个用例：注册创建小写用户名/BCrypt/审计字段/唯一 STUDENT 角色并返回安全 201（响应无密码、哈希、token），随后可登录且 `/auth/me` 返回 STUDENT；请求中伪造 `role/roles/enabled/id/passwordHash` 不能越权；重复用户名（忽略大小写）409 / 40901 且不覆盖密码；各类非法字段统一 400 / 40001 且不落库；坏 JSON 400 / 40002、错误 Content-Type 415 / 41501；用户名 4/32 边界与展示名去空白，均可注册成功。

## H2 配置与迁移设计

- **dev 文件库**：`DatabaseConfig` 只装配 dev/prod 数据源；`DatabasePathResolver` 从启动目录向上定位仓库根目录（同时包含 `backend/pom.xml` 与 `frontend/`）。`SPM_DB_PATH` 未设置时为 `仓库根/data/spm`；相对路径按仓库根解析，绝对路径按原值使用。H2 JDBC URL 为 `jdbc:h2:file:<path>;DB_CLOSE_ON_EXIT=FALSE;AUTO_SERVER=FALSE`，单实例使用，无独立端口、无 H2 Console。
- **配置注入**：`SPM_JWT_SECRET`（至少 32 字节）、`SPM_JWT_TTL_MINUTES`（默认 120）、`SPM_DB_PATH`、`SPM_DB_USERNAME`、`SPM_DB_PASSWORD`、`SPM_STORAGE_ROOT` 见 [deploy/.env.example](../deploy/.env.example)。`application-dev.yml` 可按启动目录自动读取可选 `deploy/.env`；操作系统环境变量优先。未配置 JWT 或数据库账号时启动明确失败，仓库中没有真实密钥默认值。
- **test 内存库**：`application-test.yml` 设置 `jdbc:h2:mem:spm_test`，不使用 MySQL 兼容模式；Flyway 加载相同 V1/V2，测试结束进程退出即释放，`data/` 不产生文件。
- **prod 隔离**：`application-prod.yml` 只加载 `classpath:db/migration`，不加载演示账号；部署必须注入 JWT、H2 文件路径与账号/密码，并保持后端单实例。D3 未提供生产初始化账号或容器镜像。
- **版本约定**：`V2` 已保留给 dev 演示种子，后续共享结构变更从 `V3` 开始编号；不手改已执行的 V1。详细模型见 [ER 文档](../docs/database/ER.md)。

## 安全与异常实现要点

- `UserAccountService` 从 `sys_user` 与 `sys_role` 读取用户及角色，密码仅以 BCrypt 哈希存储与比对；`JwtService` 只从环境配置加载 HMAC-SHA256 密钥，登录令牌声明包含 `uid` 与角色，但过滤器鉴权以数据库回查后的 `UserPrincipal` 角色为准。
- `JwtAuthenticationFilter` 只在 Spring Security 过滤器链中执行，不重复注册为 Servlet Filter；无效令牌只清空上下文，由 `RestAuthenticationEntryPoint` 统一 JSON 401。方法级拒绝由 `RestAccessDeniedHandler` / 全局异常统一 JSON 403。
- `GlobalExceptionHandler` 分类处理 Bean Validation、约束违反、消息不可读、404、405、415、业务异常、鉴权与访问拒绝、数据访问和未知异常；未知异常仅服务端记录，响应固定 `{"code":50001,"message":"系统繁忙，请稍后重试","data":null}`。
- `RequestIdFilter` 生成或接收受限 `X-Request-Id` 写入 MDC 与响应头；日志不打印密码或完整令牌。

## 模块边界与主责

| WBS | 模块 | 包 | 当前状态 | 主责 |
|:---|:---|:---|:---|:---|
| 1.3.1 | 用户与权限服务 | `auth`、`user` | 认证纵切已实现；公开学员自助注册已落地（2026-12-26）；其余用户管理等待后续 | 王浩天 |
| 1.3.2 | 课程与资源服务 | `course`、`resource` | 仅包边界；课程/选课 M1 待实现，资源 M2 | 黄琦铮 |
| 1.3.3 | 测试与成绩服务 | `exam`、`grade` | 仅包边界；M1 待实现，成绩仅小测 | 朱家琦 |
| 1.3.4 | 文件转换与预览服务 | `preview` | 仅包边界；M2 另行实现 R04 | 王浩天 |
| 公共底座 | 响应/异常/安全/迁移/文档 | `common`、`config` | D3 已落地 | 王浩天牵头 |

技术依据见[项目启动会纪要暨技术路线决议 v1.3 修订稿](<../deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)与[需求确认记录 v1.1 修订稿](<../deliverables/SPM-8/requirements/SPM-8 需求确认记录.md>)（两修订稿待组会追认，已发布基线为 v1.2 / v1.0）。
