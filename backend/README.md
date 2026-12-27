# backend · 后端工程

> **状态：M1 业务后端实现完成（2026-12-27，功能分支 `feat/1.3.2-course-enrollment`，待评审合并）。** 在 1.3.3 的 17 个题库/组卷/测验/成绩接口与认证 4 个接口基础上，新增课程与选课 4 个、教师课程内容 6 个接口；`CourseAccessService` 由课程模块最终实现并通过矩阵测试。全量 **45 个自动化测试通过**（含本模块新增 `CourseFlowIntegrationTest` 7 个）。资源、公告、上传与预览仍属 M2，不在本分支注册假接口。

## 已落地内容

| 能力 | 实际实现 |
|:---|:---|
| 运行与依赖 | Java 17、Spring Boot `3.4.4`、Maven Wrapper `3.9.9`、MyBatis-Plus `3.5.11`（含分页插件）、H2 `2.2.224`、Flyway `10.20.1`（由 Spring Boot 管理）、Spring Security 6.4.x、JJWT `0.12.6`、SpringDoc `2.8.6`、Actuator、Apache POI `5.3.0`（`.xlsx` 题库导入）、JUnit 5 / MockMvc |
| 数据库 | dev：H2 文件库默认落点 `仓库根目录/data/spm.mv.db`；test：独立内存 `jdbc:h2:mem:spm_test`；不依赖 MySQL、外部数据库或 Docker |
| 迁移 | `db/migration/V1__init.sql` 建 19 张业务表并写角色字典；`db/dev/V2__dev_seed.sql` 仅在 dev/test 写入 `student01`、`teacher01`、`admin01`（只存 BCrypt 哈希）；`db/dev/V3__exam_demo_seed.sql` 仅在 dev/test 写入演示课程 `SPM-DEMO`、教学团队/选课、3 道题、30 分固化试卷与 1 个 `ACTIVE` 测验 |
| 认证 | `POST /api/v1/auth/register` 公开学员自助注册（201，BCrypt 哈希、固定 `STUDENT`、不自动登录）；`POST /api/v1/auth/login` 校验 BCrypt 哈希并签发 JWT；`GET /api/v1/auth/me` 每次回查数据库；令牌缺失、无效、过期、账号禁用返回 401 |
| 授权 | `@EnableMethodSecurity` + `@PreAuthorize` 做角色入口控制；课程列表/详情及写操作再经 `CourseAccessService` 做课程级范围校验：`ADMIN` 全课程；`TEACHER` 仅教学团队所属课程，课程元数据/章节/团队需 `LEAD_TEACHER`；`STUDENT` 仅已选且已发布课程可查看章节/作答。团队外或不可见 404，可见但负责人级权限不足 403 |
| 课程与选课 | `com.spm.course` 实现课程分页/详情/创建/更新、章节树增改删、教学团队全量替换、学员选课与我的选课。TEACHER 创建课程自动登记为 `LEAD_TEACHER`；章节拒绝跨课程父级与环；删除发布子树返回 409；重复选课 409；所有写入以登录用户为审计操作人。`CourseAccessServiceImpl` 实时查询课程/团队/选课事实、不缓存 |
| 测试与成绩 | `com.spm.exam` 实现题库维护与 `.xlsx` 逐行校验导入、比例组卷与快照、测验创建/状态迁移/列表、学员开始或继续答题与幂等交卷、选择题自动评分；`com.spm.grade` 实现答卷列表与批改详情、简答题评分/发布前改分留痕、教师确认发布、学员仅查询本人已发布成绩。`com.spm.course.service.CourseAccessService` 为跨模块只读访问判定（含 `courseTitle` 只读增补） |
| 统一响应与异常 | `ApiResponse{code,message,data}`；400/401/403/404/405/409/415/422/500 对应非零业务码；错误响应不回显堆栈、SQL、表结构或内部异常，未预期异常只记录带请求 ID 的服务端日志 |
| 工程配置 | 参数校验、MyBatis-Plus 分页（`DbType.H2`）、审计自动填充、Actuator 健康检查、SpringDoc Swagger（扫描整个应用控制器）、Mapper 通过 `@MapperScan(basePackages = "com.spm", annotationClass = Mapper.class)` 扫描、请求 ID 与日志格式、`application-dev.yml` / `application-prod.yml` |

> 题库导入直接使用 Apache POI，不引入 EasyExcel；LibreOffice、资源上传或文件预览依赖仍属于 M2 能力，本轮未引入。

## 当前已实现接口（也是运行时 Swagger 展示的全部接口）

| 方法 | 路径 | 权限 | 说明 |
|:---|:---|:---|:---|
| `POST` | `/api/v1/auth/register` | 公开 | 学员自助注册：请求 `username/password/displayName`；用户名以字母开头、4–32 位字母/数字/下划线（保存转小写），密码 8–64 位可见 ASCII 且含字母与数字、不允许空白，展示名去首尾空白后 1–100 字符；返回 201 与安全用户信息（`id/username/displayName/roles`，不含 token/密码），固定角色 `STUDENT`，重复用户名（忽略大小写）409 / 40901，参数错误 400 / 40001 |
| `POST` | `/api/v1/auth/login` | 公开 | 用户名/密码登录，返回 JWT、类型、有效秒数与含角色的用户信息 |
| `GET` | `/api/v1/auth/me` | 任意已登录角色 | 返回真实用户名、展示名、角色；未登录/无效令牌 401 |
| `GET` | `/api/v1/auth/admin/access-check` | `ADMIN` | D3 方法级权限探针；学员、教师已登录访问返回 403 |
| `GET` `POST` | `/api/v1/courses` | 任意已登录 / `TEACHER`、`ADMIN` | 按角色数据范围分页浏览；创建 `DRAFT` 课程（编码不区分大小写唯一），TEACHER 创建时自动成为 `LEAD_TEACHER` |
| `GET` `PUT` | `/api/v1/courses/{courseId}` | 任意已登录 / `TEACHER`、`ADMIN` | 返回详情、章节树与教学团队；全量编辑课程基本信息与发布状态，仅负责人或 `ADMIN`，学员仅已选且已发布课程可见 |
| `POST` `PUT` `DELETE` | `/api/v1/courses/{courseId}/chapters[/{chapterId}]` | `TEACHER` / `ADMIN` | 章节树增改删；父章节须同课程且不能成环；删除连同后代子树，子树含已发布章节返回 409 |
| `PUT` | `/api/v1/courses/{courseId}/teaching-team` | `TEACHER` / `ADMIN` | 全量替换；只接受启用的 `TEACHER` 账号、至少一名 `LEAD_TEACHER`；普通成员或管理员按矩阵校验 |
| `POST` `GET` | `/api/v1/enrollments`、`/api/v1/enrollments/me` | `STUDENT` | 以登录学员身份选 `PUBLISHED` 课程，重复 409；我的选课按选课时间倒序，仅本人 |
| `GET` `POST` | `/api/v1/questions` | `TEACHER` / `ADMIN` | 题库分页查询；新增选择题或简答题 |
| `PUT` `DELETE` | `/api/v1/questions/{questionId}` | `TEACHER` / `ADMIN` | 全量编辑题目；软归档（重复归档幂等），已固化试卷保留快照 |
| `POST` | `/api/v1/questions/import` | `TEACHER` / `ADMIN` | `.xlsx`（≤5 MB）同步逐行校验导入，返回成功/失败行数与行号、列名、原因 |
| `POST` `GET` | `/api/v1/papers/assemble`、`/api/v1/papers/{paperId}` | `TEACHER` / `ADMIN` | 按题量/分值比例组卷并固化快照；查看试卷与比例复算结果 |
| `GET` `POST` | `/api/v1/exams` | 任意已登录 / `TEACHER`、`ADMIN` | 按课程范围分页查询测验；引用同课程固化试卷创建 `DRAFT` 测验 |
| `PATCH` | `/api/v1/exams/{examId}/status` | `TEACHER` / `ADMIN` | 仅允许 `DRAFT → ACTIVE → CLOSED`，`CLOSED` 为终态 |
| `POST` | `/api/v1/exams/{examId}/attempts` | `STUDENT` | 开始或继续答题；校验有效选课、课程已发布、测验 `ACTIVE` 与作答窗口 |
| `POST` | `/api/v1/attempts/{attemptId}/submit` | `STUDENT` | 本人交卷；选择题选项集合全对才得分，简答题待人工批改；重复提交返回首次回执 |
| `GET` | `/api/v1/exams/{examId}/attempts` | `TEACHER` / `ADMIN` | 分页查看已提交答卷及成绩状态，可按 `PENDING_REVIEW/PENDING_PUBLISH/PUBLISHED` 筛选 |
| `GET` | `/api/v1/attempts/{attemptId}/review` | `TEACHER` / `ADMIN` | 答卷批改详情：快照、学员答案、评分方式、评语与成绩汇总 |
| `PUT` | `/api/v1/attempts/{attemptId}/answers/{answerId}/grade` | `TEACHER` / `ADMIN` | 仅简答题可评分/改分；发布前改分须填原因，写 `grading_audit_log`；已发布改分 409 |
| `POST` | `/api/v1/exams/{examId}/grades/publish` | `TEACHER` / `ADMIN` | 确认发布全部 `PENDING_PUBLISH` 或指定 `attemptIds`，写发布审计日志 |
| `GET` | `/api/v1/grades/me` | `STUDENT` | 仅返回本人 `PUBLISHED` 成绩；未发布记录不出现在列表、计数或字段中 |
| `GET` | `/actuator/health` | 公开 | Actuator 健康检查，返回 `{"status":"UP"}`；不经过 `/api/v1`，不属于统一业务响应体 |

- Swagger UI：`http://localhost:8080/swagger-ui.html`（或 `/swagger-ui/index.html`）；OpenAPI JSON：`http://localhost:8080/v3/api-docs`。
- 运行时 Swagger 展示 M1 契约全部 **31 个业务接口**：认证与账户 4 个 + 课程与选课 4 个 + 教师课程内容 6 个 + 题库/组卷/测验/批改/成绩 17 个。健康检查 `/actuator/health` 不在 OpenAPI `paths` 中，详见 [OpenAPI v1](../docs/api/openapi-v1.yaml) 与 [API 说明](../docs/api/README.md)。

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
│   └── service/UserAccountService.java、UserAccountServiceImpl.java、UserAccountLookup.java
│                   # registerStudent 负责 BCrypt/小写化；findAccountsByIds 是课程模块只读账号摘要入口
├── course/
│   ├── controller/CourseController.java、EnrollmentController.java
│   ├── dto/CourseDtos.java
│   └── service/CourseService.java、TeachingTeamService.java、EnrollmentService.java、
│                CourseJdbcSupport.java、CourseAccessActor.java、CourseAccessDecision.java、
│                CourseAccessService.java、CourseAccessServiceImpl.java
│                # 课程/章节/团队/选课 M1 实现与 B-05 最终只读访问判定
├── resource/package-info.java     # M2 预留
├── exam/
│   ├── controller/QuestionController.java、PaperController.java、ExamController.java、AttemptController.java
│   ├── dto/QuestionDtos.java、PaperDtos.java、ExamDtos.java
│   └── service/QuestionService.java、PaperService.java、ExamService.java、
│                ExamAccessService.java、ExamJdbcSupport.java
├── grade/
│   ├── controller/GradeController.java
│   ├── dto/GradeDtos.java
│   └── service/GradeService.java
└── preview/package-info.java      # M2 预留
```

资源文件：

```text
backend/src/main/resources/
├── application.yml            # 公共配置、默认 dev profile、日志、SpringDoc、Actuator
├── application-dev.yml        # 读取可选 deploy/.env；Flyway 加 db/dev；不硬编码密钥
├── application-prod.yml       # 只加载共享迁移，不加载演示账号；参数全部由环境注入
├── db/migration/V1__init.sql  # 19 张核心表、约束、索引、角色字典
├── db/dev/V2__dev_seed.sql    # 仅 dev/test 的 BCrypt 演示账号与角色关联
└── db/dev/V3__exam_demo_seed.sql # 仅 dev/test 的演示课程、题库、固化试卷与 ACTIVE 测验

backend/src/test/
├── java/com/spm/auth/AuthFlowIntegrationTest.java、RegistrationIntegrationTest.java
├── java/com/spm/course/CourseFlowIntegrationTest.java
├── java/com/spm/exam/ExamGradeFlowIntegrationTest.java
├── java/com/spm/InfrastructureIntegrationTest.java
├── java/com/spm/DatabaseConstraintIntegrationTest.java、ProductionMigrationIsolationTest.java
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

测试覆盖（共 **45 个**测试方法/参数化用例，`./mvnw test` 2026-12-27 全量通过，0 failure / 0 error / 0 skipped）：D3 的认证纵切、学员自助注册、1.3.3 的 `ExamGradeFlowIntegrationTest` 5 个用例保持通过；`DatabaseConstraintIntegrationTest` 验证 19 张业务表与 CHECK 约束；`ProductionMigrationIsolationTest` 验证生产迁移隔离；`InfrastructureIntegrationTest` 校验运行时 OpenAPI 的已实现路径集与契约 31 个操作一致。新增 `CourseFlowIntegrationTest` 7 个集成用例：

1. 教师创建课程自动登记为负责人；草稿不对学员可见、非团队教师不可见、管理员可查看全部；更新标题/状态后学员列表同步。
2. 创建/更新参数校验、重复编码（含大小写）、页码/关键字/状态边界与 401/403/409/400 统一响应。
3. 章节树新增/排序/编辑/删除；阻止自身或后代成环、跨课程父章节；子树含已发布章节时删除 409；草稿子树级联删除。
4. 教学团队全量替换；非团队成员 404、普通成员写入 403、负责人转移立即生效、管理员可管理；缺少负责人或非 TEACHER 账号 422，重复 userId/空成员 400。
5. 选课：仅 STUDENT 可为登录本人选 `PUBLISHED` 课程、重复 409、未发布/不存在 404；我的选课分页仅本人；学员详情只返回已发布章节；归档后不再可见。
6. 管理员创建/编辑/发布课程、新增章节并可分配教学团队；教师随后可见。
7. `CourseAccessService` 矩阵：ADMIN、LEAD_TEACHER、TEACHER、ASSISTANT、非团队教师、已选/未选学员、草稿/发布/归档状态、团队角色和选课变更后的实时重算；不存在课程全 false，`courseTitle` 可空。

既有 `ExamGradeFlowIntegrationTest` 5 个集成用例：

1. 完整闭环：题库查询/新增 → 比例组卷 → 创建并发布测验 → 学员开始答题与交卷 → 教师查看答卷与批改详情 → 简答题评分 → 发布成绩 → 学员查分；验证选择题自动得分、简答题待批改、未发布不可见、审计日志 2 条、试卷快照不受题库编辑/归档影响。
2. `.xlsx` 批量导入部分成功：2 行中 1 行有效、1 行错误，返回 `PARTIAL`、错误行号 3，题库仅新增有效 1 题。
3. 越权与角色入口：外团队教师新建题目返回 404 / 40401，学员写接口返回 403 / 40301。
4. 不带 `courseId` 的测验列表数据范围：学员与教师看不到其他课程的 `ACTIVE` 测验，管理员可见（2026-12-26 系统测试发现并修复的缺陷，见[系统测试记录](../docs/acceptance/M1-exam-grade-system-test.md)）。
5. `CourseAccessService` 的 B-05 语义：管理员、教学团队教师、已选且课程已发布学生、草稿课程学生不可作答、未知课程。

## H2 配置与迁移设计

- **dev 文件库**：`DatabaseConfig` 只装配 dev/prod 数据源；`DatabasePathResolver` 从启动目录向上定位仓库根目录（同时包含 `backend/pom.xml` 与 `frontend/`）。`SPM_DB_PATH` 未设置时为 `仓库根/data/spm`；相对路径按仓库根解析，绝对路径按原值使用。H2 JDBC URL 为 `jdbc:h2:file:<path>;DB_CLOSE_ON_EXIT=FALSE;AUTO_SERVER=FALSE`，单实例使用，无独立端口、无 H2 Console。
- **配置注入**：`SPM_JWT_SECRET`（至少 32 字节）、`SPM_JWT_TTL_MINUTES`（默认 120）、`SPM_DB_PATH`、`SPM_DB_USERNAME`、`SPM_DB_PASSWORD`、`SPM_STORAGE_ROOT` 见 [deploy/.env.example](../deploy/.env.example)。`application-dev.yml` 可按启动目录自动读取可选 `deploy/.env`；操作系统环境变量优先。未配置 JWT 或数据库账号时启动明确失败，仓库中没有真实密钥默认值。
- **test 内存库**：`application-test.yml` 设置 `jdbc:h2:mem:spm_test`，不使用 MySQL 兼容模式；Flyway 加载 V1 与 dev 目录的 V2/V3，测试结束进程退出即释放，`data/` 不产生文件。
- **prod 隔离**：`application-prod.yml` 只加载 `classpath:db/migration`（当前仅 V1），不加载演示账号与演示测验；部署必须注入 JWT、H2 文件路径与账号/密码，并保持后端单实例。仓库已提供 `backend/Dockerfile` 与部署脚本，但生产环境的教师/管理员初始化账号仍需运维流程或后续迁移脚本补充。
- **版本约定**：`V2`、`V3` 已用于 dev/test 演示种子，后续共享结构变更从 `V4` 开始编号；不手改已执行的 V1。详细模型见 [ER 文档](../docs/database/ER.md)。

## 安全与异常实现要点

- `UserAccountService` 从 `sys_user` 与 `sys_role` 读取用户及角色，密码仅以 BCrypt 哈希存储与比对；`JwtService` 只从环境配置加载 HMAC-SHA256 密钥，登录令牌声明包含 `uid` 与角色，但过滤器鉴权以数据库回查后的 `UserPrincipal` 角色为准。
- `JwtAuthenticationFilter` 只在 Spring Security 过滤器链中执行，不重复注册为 Servlet Filter；无效令牌只清空上下文，由 `RestAuthenticationEntryPoint` 统一 JSON 401。方法级拒绝由 `RestAccessDeniedHandler` / 全局异常统一 JSON 403。
- `GlobalExceptionHandler` 分类处理 Bean Validation、约束违反、消息不可读、404、405、415、业务异常、鉴权与访问拒绝、数据访问和未知异常；未知异常仅服务端记录，响应固定 `{"code":50001,"message":"系统繁忙，请稍后重试","data":null}`。
- `RequestIdFilter` 生成或接收受限 `X-Request-Id` 写入 MDC 与响应头；日志不打印密码或完整令牌。

## 模块边界与主责

| WBS | 模块 | 包 | 当前状态 | 主责 |
|:---|:---|:---|:---|:---|
| 1.3.1 | 用户与权限服务 | `auth`、`user` | 认证纵切已实现；公开学员自助注册已落地（2026-12-26）；其余用户管理等待后续 | 王浩天 |
| 1.3.2 | 课程与资源服务 | `course`、`resource` | 课程/章节/团队/选课 10 个 M1 接口已实现，`CourseAccessService` 最终实现并覆盖 7 个课程集成用例；资源元数据/上传/公告/预览属 M2 | 黄琦铮 |
| 1.3.3 | 测试与成绩服务 | `exam`、`grade` | 已实现题库、组卷、测验、答卷、批改、发布与学员查分 17 个接口，成绩仅小测；5 个集成测试通过 | 朱家琦 |
| 1.3.4 | 文件转换与预览服务 | `preview` | 仅包边界；M2 另行实现 R04 | 王浩天 |
| 公共底座 | 响应/异常/安全/迁移/文档 | `common`、`config` | D3 已落地 | 王浩天牵头 |

技术依据见[项目启动会纪要暨技术路线决议 v1.3 修订稿](<../deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)与[需求确认记录 v1.1 修订稿](<../deliverables/SPM-8/requirements/SPM-8 需求确认记录.md>)（两修订稿待组会追认，已发布基线为 v1.2 / v1.0）。
