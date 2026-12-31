# backend · 后端工程

> **状态：M2 业务后端已全部实现并合并到 `main`。** 在 M1 31 个接口上新增课程资源 12 个、课程公告 6 个、课程留言板 3 个与文件在线预览 3 个接口（共 55 个业务操作，OpenAPI v1.4.0）；迁移新增 V4（资源/分片/公告 4 表）与 V5（`message` 1 表）。全量共 **89 个自动化测试方法/参数化用例**：默认执行 86 个通过、3 个可选真实 LibreOffice 转换用例跳过；显式开启 `SPM_REAL_LIBREOFFICE_TEST=true` 后 3 个真实转换用例全部通过。对应前端页面、独立教师留言管理页、管理员端四个业务页面与文件转换/在线预览均已合并交付。

## 已落地内容

| 能力 | 实际实现 |
|:---|:---|
| 运行与依赖 | Java 17、Spring Boot `3.4.4`、Maven Wrapper `3.9.9`、MyBatis-Plus `3.5.11`（含分页插件）、H2 `2.2.224`、Flyway `10.20.1`（由 Spring Boot 管理）、Spring Security 6.4.x、JJWT `0.12.6`、SpringDoc `2.8.6`、Actuator、Apache POI `5.3.0`（`.xlsx` 题库导入）、JUnit 5 / MockMvc |
| 数据库 | dev：H2 文件库默认落点 `仓库根目录/data/spm.mv.db`；test：独立内存 `jdbc:h2:mem:spm_test`；不依赖 MySQL、外部数据库或 Docker |
| 迁移 | `db/migration/V1__init.sql` 建 19 张 M1 业务表与角色字典；`db/dev/V2__dev_seed.sql` 仅 dev/test 演示账号；`db/dev/V3__exam_demo_seed.sql` 仅 dev/test 演示课程/题库/试卷/测验；`db/migration/V4__resources_and_announcements.sql` 新增 `resource`、`resource_upload_session`、`resource_upload_part`、`announcement` 4 表；**`db/migration/V5__course_messages.sql` 新增 `message` 课程留言 1 表**（共享，共 24 张业务表） |
| 认证 | `POST /api/v1/auth/register` 公开学员自助注册（201，BCrypt 哈希、固定 `STUDENT`、不自动登录）；`POST /api/v1/auth/login` 校验 BCrypt 哈希并签发 JWT；`GET /api/v1/auth/me` 每次回查数据库；令牌缺失、无效、过期、账号禁用返回 401 |
| 授权 | `@EnableMethodSecurity` + `@PreAuthorize` 做角色入口控制；课程/章节/团队/资源/公告/留言/题库/测验继续经 `CourseAccessService` 做课程级范围校验：`ADMIN` 全课程；`TEACHER` 仅教学团队所属课程，课程元数据/章节/团队需 `LEAD_TEACHER`，资源/公告使用 `canTeach`（普通团队成员可维护）；`STUDENT` 仅已选且已发布课程可读取已发布章节/资源/公告、查看/发表/回复留言与作答；留言删除允许作者本人或 `canManageCourse`（课程负责人 `LEAD_TEACHER`、`ADMIN`）。团队外或不可见 404，可见但权限不足 403 |
| 课程与选课 | `com.spm.course` 实现课程分页/详情/创建/更新、章节树增改删、教学团队全量替换、学员选课与我的选课。TEACHER 创建课程自动登记为 `LEAD_TEACHER`；章节拒绝跨课程父级与环；删除发布子树返回 409；重复选课 409；所有写入以登录用户为审计操作人。`CourseAccessServiceImpl` 实时查询课程/团队/选课事实、不缓存 |
| 课程资源与分片上传 | `com.spm.resource` 实现资源策略、角色范围列表/详情、multipart 直传、元数据编辑/删除、受保护下载；`ResourceFileStore` 在 `SPM_STORAGE_ROOT` 按 SHA-256 内容寻址保存 blob，默认白名单 `.docx/.pptx/.md`、50 MiB、5 MiB 分片；`ResourceUploadService` 支持续传会话复用、分片校验、整体 SHA-256/容器校验、秒传、取消与幂等 complete。`ResourceUploadController` 使用 `/api/v1/resource-uploads` |
| 课程公告 | `com.spm.course` 新增 `AnnouncementController`/`AnnouncementService`：按 `CourseAccessService` 范围列出、新建/编辑、`PATCH /pin` 置顶、发布/撤回/归档状态、删除；`published_at` 与 PUBLISHED 成对（应用 + CHECK）；学员列表强制只读 PUBLISHED，草稿置顶不泄露 |
| 课程留言板 | `com.spm.course` 新增 `MessageController`/`MessageService`：`GET /api/v1/messages?courseId=...` 分页列出主留言（倒序）并内嵌同课程回复（升序），`total` 只统计主留言；`POST /api/v1/messages` 发表主留言或单层回复（`parentId` 必须指向同课程主留言，不支持多级嵌套）；`DELETE /api/v1/messages/{messageId}` 作者本人或课程管理者可删，主留言删除时数据库级联删除回复；作者只取自登录令牌，忽略前端伪造的 `authorId`；内容去空白后 1–1000 字符；列表/发表/回复/删除均按 `CourseAccessService` 校验课程可见性，不可见返回 404 |
| 测试与成绩 | `com.spm.exam` 实现题库维护与 `.xlsx` 逐行校验导入、比例组卷与快照、测验创建/状态迁移/列表、学员开始或继续答题与幂等交卷、选择题自动评分；`com.spm.grade` 实现答卷列表与批改详情、简答题评分/发布前改分留痕、教师确认发布、学员仅查询本人已发布成绩。`com.spm.course.service.CourseAccessService` 为跨模块只读访问判定（含 `courseTitle` 只读增补） |
| 统一响应与异常 | `ApiResponse{code,message,data}`；400/401/403/404/405/409/415/422/500 对应非零业务码；错误响应不回显堆栈、SQL、表结构或内部异常，未预期异常只记录带请求 ID 的服务端日志 |
| 文件转换与在线预览（1.3.4） | `com.spm.preview` 实现 3 个预览接口、状态机与错误码；`LibreOfficePreviewConverter` 以独立临时目录/用户配置调用 `soffice.com` 将 `.docx/.pptx` 转 PDF，支持超时、取消与进程树清理；`PreviewService` 使用有界线程池、同资源单飞、有限重试与 `QUEUED→CONVERTING→READY/FAILED` 状态；`PdfOutputValidator` 校验 `%PDF-`、`%%EOF`、`startxref`、页数与大小；`PreviewCache` 基于资源 SHA-256/转换器标识的磁盘缓存并防路径穿越；`.md` 由前端安全渲染。预览复用资源下载的课程与发布状态可见性，不新增数据库表/迁移 |
| 工程配置 | 参数校验、MyBatis-Plus 分页（`DbType.H2`）、审计自动填充、Actuator 健康检查、SpringDoc Swagger（扫描整个应用控制器）、Mapper 通过 `@MapperScan(basePackages = "com.spm", annotationClass = Mapper.class)` 扫描、请求 ID 与日志格式、`app.preview.*` 预览配置、`application-dev.yml` / `application-prod.yml` |

> 题库导入直接使用 Apache POI，不引入 EasyExcel；文件转换由外部 LibreOffice Headless 进程完成，不增加 JVM 内的 Office 转换库依赖。`.doc/.ppt` 不在默认支持范围；`.md` 不需要转换器。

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

### M2 / 1.3.2 新增接口（18 个）

| 方法 | 路径 | 权限 | 说明 |
|:---|:---|:---|:---|
| `GET` | `/api/v1/resources/policy` | 任意已登录角色 | 上传白名单/单文件上限/分片大小；默认 `.docx,.pptx,.md`、50 MiB、5 MiB，可由 `SPM_STORAGE_*` 配置 |
| `GET` | `/api/v1/resources` | 任意已登录角色 | 必填 courseId；教师/ADMIN 可按 keyword/status 看全部，学员强制仅 PUBLISHED |
| `POST` | `/api/v1/resources` | `TEACHER` / `ADMIN` | multipart 直接上传（courseId、title、description、file）；创建 DRAFT；白名单/大小/OOXML/UTF-8 校验 |
| `GET` `PUT` `DELETE` | `/api/v1/resources/{resourceId}` | 任意已登录 / `TEACHER`、`ADMIN` | 详情可见性；全量编辑标题/描述/状态；删除元数据并在最后一个引用时清理 blob |
| `GET` | `/api/v1/resources/{resourceId}/download` | 任意已登录角色 | 鉴权后二进制附件流；Content-Disposition 安全编码原文件名；不暴露物理路径 |
| `POST` | `/api/v1/resource-uploads` | `TEACHER` / `ADMIN` | 初始化/续传/秒传；返回 uploadId、chunkSize、totalParts、uploadedParts；同指纹复用 UPLOADING 会话 |
| `GET` `DELETE` | `/api/v1/resource-uploads/{uploadId}` | `TEACHER` / `ADMIN` | 上传人或 ADMIN 查询状态 / 取消 UPLOADING 并清分片；取消后幂等，COMPLETED 取消 409 |
| `PUT` | `/api/v1/resource-uploads/{uploadId}/parts/{partNumber}` | `TEACHER` / `ADMIN` | multipart 上传单个分片（编号 1..totalParts），校验字节数并幂等覆盖，返回最新 uploadedParts |
| `POST` | `/api/v1/resource-uploads/{uploadId}/complete` | `TEACHER` / `ADMIN` | 合并全部有效分片，校验总大小、整体 SHA-256、内容强校验后创建 DRAFT；缺片/篡改 422、已取消 409、重复完成幂等 |
| `GET` `POST` | `/api/v1/announcements` | 任意已登录 / `TEACHER`、`ADMIN` | 按课程分页（学员仅 PUBLISHED、pinned 优先）；新建（status 默认 DRAFT、pinned 默认 false） |
| `GET` `PUT` `DELETE` | `/api/v1/announcements/{announcementId}` | 任意已登录 / `TEACHER`、`ADMIN` | 详情按发布状态可见；全量编辑标题/内容/status/pinned；物理删除 |
| `PATCH` | `/api/v1/announcements/{announcementId}/pin` | `TEACHER` / `ADMIN` | 仅切换 pinned，不改发布状态和 publishedAt；草稿置顶不对学员公开 |

### M2 / 1.3.2 留言板新增接口（3 个，1.1.6 陈宏宇）

| 方法 | 路径 | 权限 | 说明 |
|:---|:---|:---|:---|
| `GET` | `/api/v1/messages` | 任意已登录角色（须课程可见） | 必填 `courseId`、可选 `page`（默认 1）、`size`（默认 10，最大 100）；分页返回主留言及内嵌回复与作者显示名；非课程可见者 404 / 40401；参数缺失/非数字 400 / 40002，越界或 `courseId` 非正 400 / 40001 |
| `POST` | `/api/v1/messages` | 任意已登录角色（须课程可见） | 请求 `courseId`、`content`、可选 `parentId`；201 返回新留言（回复时 `replies` 为空数组）；内容去空白后 1–1000 字符；回复目标不存在/跨课程/为回复或 `parentId` 非正返回 400 / 40001（`parentId` 非数字 400 / 40002）；未知字段与 `authorId` 被忽略，作者只取自登录令牌 |
| `DELETE` | `/api/v1/messages/{messageId}` | 作者本人，或 `LEAD_TEACHER` / `ADMIN` 等课程管理者 | 物理删除并返回 `{messageId, deleted:true}`；主留言级联删除同课程回复；不存在（含非正 ID）或课程不可见 404 / 40401，非数字路径参数 400 / 40002，可见但非作者且无管理权限 403 / 40301 |

### M2 / 1.3.4 新增接口（3 个，王浩天）

| 方法 | 路径 | 权限 | 说明 |
|:---|:---|:---|:---|
| `GET` | `/api/v1/resources/{resourceId}/preview` | 与资源下载同口径（课程可见且资源已发布；教师/管理员可预览未发布资源） | 查询预览状态，无副作用；不存在的资源/不可见统一 404，未就绪 409 / 40902，失败 409 / 40903 并带可重试标记。 |
| `POST` | `/api/v1/resources/{resourceId}/preview` | 与资源下载同口径 | 发起或加入转换；排队/转换中返回 202，终态或 Markdown 返回 200 READY；资源删除后触发缓存驱逐与任务取消。 |
| `GET` | `/api/v1/resources/{resourceId}/preview/content` | 与资源下载同口径 | Markdown 返回 `text/markdown; charset=utf-8` 原文（`nosniff`、`private, no-store`、CSP sandbox）；Office 返回 `application/pdf` inline 字节流。未就绪/失败同上，转换器不可用 503 / 50302。 |

- 预览新增错误码：`40902 PREVIEW_NOT_READY`、`40903 PREVIEW_FAILED`、`42202 PREVIEW_UNSUPPORTED_TYPE`、`42203 PREVIEW_SOURCE_INVALID`、`42204 PREVIEW_SOURCE_TOO_LARGE`、`50301 PREVIEW_QUEUE_FULL`、`50302 PREVIEW_CONVERTER_UNAVAILABLE`。预览失败码（如 `PREVIEW_TIMEOUT`、`PREVIEW_CONVERTER_FAILED`、`PREVIEW_OUTPUT_INVALID`）只返回用户安全提示，内部 stderr/路径仅写服务端日志。
- 预览配置由 `app.preview.*` 映射 `SPM_PREVIEW_*` 环境变量：缓存 `cache-root`、临时 `work-root`、`max-concurrency`、`queue-capacity`、`timeout`、`max-attempts`、`max-source-bytes`、`max-pdf-bytes`、`max-pdf-pages`、`converter-version` 与 `libreoffice-executable`（支持 `SPM_SOFFICE` 回退和 PATH/常见位置探测）。详见 [`application.yml`](src/main/resources/application.yml) 与[根 README 环境变量说明](../README.md#2-准备本地开发环境变量)。

- Swagger UI：`http://localhost:8080/swagger-ui.html`（或 `/swagger-ui/index.html`）；OpenAPI JSON：`http://localhost:8080/v3/api-docs`。
- 运行时 Swagger 展示契约全部 **55 个业务接口**：M1 31 个 + M2 资源 12 个 + M2 公告 6 个 + M2 留言板 3 个 + 1.3.4 在线预览 3 个。健康检查 `/actuator/health` 不在 OpenAPI `paths` 中，详见 [OpenAPI v1.4.0](../docs/api/openapi-v1.yaml) 与 [API 说明](../docs/api/README.md)。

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
│   ├── controller/CourseController.java、EnrollmentController.java、AnnouncementController.java、MessageController.java
│   ├── dto/CourseDtos.java、AnnouncementDtos.java、MessageDtos.java
│   └── service/CourseService.java、TeachingTeamService.java、EnrollmentService.java、AnnouncementService.java、MessageService.java、
│                CourseJdbcSupport.java、CourseAccessActor.java、CourseAccessDecision.java、
│                CourseAccessService.java、CourseAccessServiceImpl.java
│                # 课程/章节/团队/选课/公告/留言 与 B-05 最终只读访问判定
├── resource/
│   ├── controller/ResourceController.java、ResourceUploadController.java
│   ├── dto/ResourceDtos.java
│   └── service/ResourceService.java、ResourceUploadService.java、ResourceFileStore.java、ResourceJdbcSupport.java
│                # 资源元数据/直传/受保护下载、分片会话/断点续传/秒传、存储与内容强校验
├── exam/
│   ├── controller/QuestionController.java、PaperController.java、ExamController.java、AttemptController.java
│   ├── dto/QuestionDtos.java、PaperDtos.java、ExamDtos.java
│   └── service/QuestionService.java、PaperService.java、ExamService.java、
│                ExamAccessService.java、ExamJdbcSupport.java
├── grade/
│   ├── controller/GradeController.java
│   ├── dto/GradeDtos.java
│   └── service/GradeService.java
├── preview/
│   ├── controller/PreviewController.java
│   ├── dto/PreviewDtos.java
│   ├── config/PreviewProperties.java
│   ├── converter/OfficePreviewConverter.java、LibreOfficePreviewConverter.java
│   ├── model/PreviewStatus.java、PreviewRenderMode.java、PreviewFailureCode.java、PreviewConversionException.java
│   └── service/PreviewService.java、PreviewJob.java、PreviewCache.java、PdfOutputValidator.java
│                # 1.3.4 在线预览：状态查询/发起/内容、有界队列、LO 进程、PDF 校验与磁盘缓存
```

资源文件：

```text
backend/src/main/resources/
├── application.yml            # 公共配置、默认 dev profile、日志、SpringDoc、Actuator
├── application-dev.yml        # 读取可选 deploy/.env；Flyway 加 db/dev；不硬编码密钥
├── application-prod.yml       # 只加载共享迁移，不加载演示账号；参数全部由环境注入
├── db/migration/V1__init.sql  # 19 张核心表、约束、索引、角色字典
├── db/migration/V4__resources_and_announcements.sql # resource / upload_session / upload_part / announcement 四表
├── db/migration/V5__course_messages.sql # message 课程留言表（主留言/单层回复、同课程复合外键、内容 CHECK、索引）
├── db/dev/V2__dev_seed.sql    # 仅 dev/test 的 BCrypt 演示账号与角色关联
└── db/dev/V3__exam_demo_seed.sql # 仅 dev/test 的演示课程、题库、固化试卷与 ACTIVE 测验

backend/src/test/
├── java/com/spm/auth/AuthFlowIntegrationTest.java、RegistrationIntegrationTest.java
├── java/com/spm/course/CourseFlowIntegrationTest.java、AnnouncementM2IntegrationTest.java、MessageBoardIntegrationTest.java
├── java/com/spm/resource/ResourceM2IntegrationTest.java
├── java/com/spm/preview/PreviewIntegrationTest.java、PreviewQueueIntegrationTest.java、FakeOfficePreviewConverter.java
├── java/com/spm/preview/service/PdfOutputValidatorTest.java、PreviewCacheTest.java
├── java/com/spm/preview/LibreOfficePreviewConverterRealTest.java（可选真实转换）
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

测试覆盖（共 **89 个**测试方法/参数化用例，2026-12-31 主线 `main` 全量通过：默认 86 个执行通过、0 failure / 0 error、3 个可选真实 LibreOffice 用例 skipped；另显式开启 `SPM_REAL_LIBREOFFICE_TEST=true` 实跑 3 个真实转换用例 `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`）：D3 的认证纵切、学员自助注册、1.3.3 的 `ExamGradeFlowIntegrationTest` 5 个用例保持通过；`DatabaseConstraintIntegrationTest` 验证 24 张业务表（含 V4 资源/公告 4 表、V5 留言 1 表）与 CHECK 约束；`ProductionMigrationIsolationTest` 验证生产迁移隔离且共享迁移包含 V4、V5；`InfrastructureIntegrationTest` 校验运行时 OpenAPI 的已实现路径集与契约 55 个操作一致、全部为 `implemented`。`CourseFlowIntegrationTest` 7 个集成用例：

1. 教师创建课程自动登记为负责人；草稿不对学员可见、非团队教师不可见、管理员可查看全部；更新标题/状态后学员列表同步。
2. 创建/更新参数校验、重复编码（含大小写）、页码/关键字/状态边界与 401/403/409/400 统一响应。
3. 章节树新增/排序/编辑/删除；阻止自身或后代成环、跨课程父章节；子树含已发布章节时删除 409；草稿子树级联删除。
4. 教学团队全量替换；非团队成员 404、普通成员写入 403、负责人转移立即生效、管理员可管理；缺少负责人或非 TEACHER 账号 422，重复 userId/空成员 400。
5. 选课：仅 STUDENT 可为登录本人选 `PUBLISHED` 课程、重复 409、未发布/不存在 404；我的选课分页仅本人；学员详情只返回已发布章节；归档后不再可见。
6. 管理员创建/编辑/发布课程、新增章节并可分配教学团队；教师随后可见。
7. `CourseAccessService` 矩阵：ADMIN、LEAD_TEACHER、TEACHER、ASSISTANT、非团队教师、已选/未选学员、草稿/发布/归档状态、团队角色和选课变更后的实时重算；不存在课程全 false，`courseTitle` 可空。

M2 新增 `ResourceM2IntegrationTest` 6 个、`AnnouncementM2IntegrationTest` 3 个：

- 资源：直传→DRAFT 不可见→编辑发布→学员可列表/下载且字节一致→删除后链接受阻；白名单（`.txt` 422）、零字节 400、坏 UTF-8 Markdown 422、伪装 Word/缺主部件 422、超限 422、合法 docx/pptx 可上传；分片初始化 3 片、缺片 complete 422、错长度片 400、续传 init 复用同 uploadId 并返回已有片、按序补传后整体 SHA-256/内容校验通过并创建 DRAFT、重复 complete 幂等、同指纹秒传复用 blob；分片篡改 422、取消清理/幂等、取消后上传/完成 409、上传人隔离；共享 blob 删除最后一个引用前仍可下载；列表分页/关键字/状态/角色范围/权限。
- 公告：草稿→发布、PUBLISHED 再编辑保持 publishedAt、归档清空 publishedAt、重新发布写新时间、PUBLISHED 学员可见/草稿与归档学员 404；置顶优先排序、草稿置顶仍对学员隐藏、随后发布才置顶可见；团队普通教师可维护、外团队/学员 403/404、401/400 校验；`published_at` 与状态 CHECK 约束。

M2 留言板新增 `MessageBoardIntegrationTest` 5 个：

- 已选课学员可查看/发布主留言、回复主留言并在列表中看到内嵌回复与作者显示名；分页 `total` 只统计主留言、主留言倒序/回复升序；发布与回复返回 201；作者只能删除本人留言，删除主留言级联删除回复。
- 课程管理者（负责人 `LEAD_TEACHER`、管理员）可删除任意留言；普通团队成员与其他已选学员不能删除他人留言（403 / 40301），但可删除自己的留言；未选课学员、无关教师对列表/发言/回复/删除均 404 / 40401，跨课程留言不可见、不可删；伪造 `authorId` 被忽略。
- 回复必须指向同课程主留言：跨课程父留言、回复的回复、不存在的父留言、`parentId` 为 0 或负数均 400 / 40001；草稿课程对学员不可见（404 / 40401），教学团队与管理员可查看。
- 未登录/无效令牌 401 / 40101；`courseId`/`content`/`parentId`/分页参数缺失或类型错误 400 / 40002，越界/空白/超长 400 / 40001；1000 字上界允许、1001 字拒绝；未知字段忽略且不落库。
- 数据库约束：内容去空白 CHECK、同课程复合外键、`author_id` 外键、主留言删除级联删除回复，以及 `(course_id, parent_id, created_at)`、`parent_id`、`author_id` 索引。

1.3.4 在线预览新增测试 29 个（`PreviewIntegrationTest` 6、`PreviewQueueIntegrationTest` 3、`PdfOutputValidatorTest` 9、`PreviewCacheTest` 8、`LibreOfficePreviewConverterRealTest` 3）：

- 预览集成测试覆盖状态查询无副作用、并发/幂等发起（202 排队/转换、终态 200）、Office 转换完成后 PDF inline 内容、Markdown 原文与安全响应头、权限/课程可见性/未发布资源、非法类型/损坏源文件/超限与资源删除后的缓存驱逐/任务取消。
- 队列测试覆盖有界队列满 `50301`、同资源单飞、可重试错误按 `max-attempts` 重试、超时/失败终态与转换器不可用 `50302`、线程池隔离。
- PDF 校验与缓存单测覆盖 `%PDF-`、`%%EOF`、`startxref`、页数/大小上限、缓存键与路径穿越拒绝、原子发布、损坏/残留清理与删除驱逐。
- 可选真实转换测试用本机 LibreOffice `26.2.4.2` 覆盖 `.docx`（3 页）、`.pptx`（5 页）与超时/进程树清理；5 个非法源文件样例在前置校验被拒绝。测试详情与残余限制见[1.3.4 系统测试记录](../docs/acceptance/M2-online-preview-system-test.md)。

既有 `ExamGradeFlowIntegrationTest` 5 个集成用例：

1. 完整闭环：题库查询/新增 → 比例组卷 → 创建并发布测验 → 学员开始答题与交卷 → 教师查看答卷与批改详情 → 简答题评分 → 发布成绩 → 学员查分；验证选择题自动得分、简答题待批改、未发布不可见、审计日志 2 条、试卷快照不受题库编辑/归档影响。
2. `.xlsx` 批量导入部分成功：2 行中 1 行有效、1 行错误，返回 `PARTIAL`、错误行号 3，题库仅新增有效 1 题。
3. 越权与角色入口：外团队教师新建题目返回 404 / 40401，学员写接口返回 403 / 40301。
4. 不带 `courseId` 的测验列表数据范围：学员与教师看不到其他课程的 `ACTIVE` 测验，管理员可见（2026-12-26 系统测试发现并修复的缺陷，见[系统测试记录](../docs/acceptance/M1-exam-grade-system-test.md)）。
5. `CourseAccessService` 的 B-05 语义：管理员、教学团队教师、已选且课程已发布学生、草稿课程学生不可作答、未知课程。

## H2 配置与迁移设计

- **dev 文件库**：`DatabaseConfig` 只装配 dev/prod 数据源；`DatabasePathResolver` 从启动目录向上定位仓库根目录（同时包含 `backend/pom.xml` 与 `frontend/`）。`SPM_DB_PATH` 未设置时为 `仓库根/data/spm`；相对路径按仓库根解析，绝对路径按原值使用。H2 JDBC URL 为 `jdbc:h2:file:<path>;DB_CLOSE_ON_EXIT=FALSE;AUTO_SERVER=FALSE`，单实例使用，无独立端口、无 H2 Console。
- **配置注入**：`SPM_JWT_SECRET`（至少 32 字节）、`SPM_JWT_TTL_MINUTES`（默认 120）、`SPM_DB_PATH`、`SPM_DB_USERNAME`、`SPM_DB_PASSWORD`、`SPM_STORAGE_ROOT`、`SPM_STORAGE_MAX_FILE_SIZE_BYTES`、`SPM_STORAGE_CHUNK_SIZE_BYTES`、`SPM_STORAGE_ALLOWED_EXTENSIONS`、`SPM_MULTIPART_MAX_FILE_SIZE`、`SPM_MULTIPART_MAX_REQUEST_SIZE` 见 [deploy/.env.example](../deploy/.env.example)；预览配置 `SPM_PREVIEW_CACHE_ROOT`、`SPM_PREVIEW_WORK_ROOT`、`SPM_PREVIEW_MAX_CONCURRENCY`、`SPM_PREVIEW_QUEUE_CAPACITY`、`SPM_PREVIEW_TIMEOUT`、`SPM_PREVIEW_MAX_ATTEMPTS`、`SPM_PREVIEW_MAX_SOURCE_BYTES`、`SPM_PREVIEW_MAX_PDF_BYTES`、`SPM_PREVIEW_MAX_PDF_PAGES`、`SPM_PREVIEW_CONVERTER_VERSION`、`SPM_PREVIEW_LIBREOFFICE_EXECUTABLE`（或 `SPM_SOFFICE`）见 [`application.yml`](src/main/resources/application.yml) 与根 README。`application-dev.yml` 可按启动目录自动读取可选 `deploy/.env`；操作系统环境变量优先。未配置 JWT 或数据库账号时启动明确失败，仓库中没有真实密钥默认值。资源根目录及预览缓存/临时目录相对路径按仓库根解析；资源目录与 H2 文件一起备份，不对 Nginx 静态暴露；预览缓存可丢弃重建，但不应对外静态暴露。
- **资源存储与校验**：内容按 SHA-256 发布到 `SPM_STORAGE_ROOT/blobs/<前2位>/<sha256>`，原始文件名仅清理后展示/下载；分片在 `uploads/<uploadId>/<part>.part`，完整上传后清理；临时文件在 `tmp/`。默认只接受 `.docx/.pptx/.md`，单文件 50 MiB、分片 5 MiB；OOXML 校验 ZIP/必要部件与解压上限，Markdown 校验 UTF-8/NUL，满足 D4 预研对伪装文件、零字节与压缩炸弹的输入门禁。Q-01 未确认，这些值只作为可配置的工程默认值。
- **test 内存库**：`application-test.yml` 设置 `jdbc:h2:mem:spm_test`，不使用 MySQL 兼容模式；Flyway 加载 V1–V5 与 dev 目录的 V2/V3，测试结束进程退出即释放数据库文件；存储测试由 `@DynamicPropertySource` 指向每个测试类的系统临时目录，`data/` 不产生文件。
- **prod 隔离**：`application-prod.yml` 只加载 `classpath:db/migration`（当前 V1、V4、V5），不加载演示账号与演示测验；部署必须注入 JWT、H2 文件路径与账号/密码、资源存储目录，并保持后端单实例。Office 预览还要求部署环境提供 LibreOffice Headless 与中文字体，并配置 `SPM_PREVIEW_*` 目录与可执行文件；当前 `backend/Dockerfile` 未包含 LibreOffice，需按[部署说明](../deploy/README.md)扩展镜像或改用裸机环境并实测。生产环境的教师/管理员初始化账号仍需运维流程或后续迁移脚本补充。**2026-12-31 项目已确定 [M2 本地收尾范围与验收口径](../docs/acceptance/M2-local-scope-decision.md)：本次不交付部署，以上 prod/容器事项保留为未来上线前置条件，不作为本地收尾阻塞。**
- **版本约定**：`V4` 已用于资源/公告共享迁移，`V5` 已用于课程留言板共享迁移；后续共享结构变更从 `V6` 开始编号，不手改已执行的 V1/V4/V5；V2/V3 继续仅作 dev/test 种子。详细模型见 [ER 文档](../docs/database/ER.md)。

## 安全与异常实现要点

- `UserAccountService` 从 `sys_user` 与 `sys_role` 读取用户及角色，密码仅以 BCrypt 哈希存储与比对；`JwtService` 只从环境配置加载 HMAC-SHA256 密钥，登录令牌声明包含 `uid` 与角色，但过滤器鉴权以数据库回查后的 `UserPrincipal` 角色为准。
- `JwtAuthenticationFilter` 只在 Spring Security 过滤器链中执行，不重复注册为 Servlet Filter；无效令牌只清空上下文，由 `RestAuthenticationEntryPoint` 统一 JSON 401。方法级拒绝由 `RestAccessDeniedHandler` / 全局异常统一 JSON 403。
- `GlobalExceptionHandler` 分类处理 Bean Validation、约束违反、消息不可读、multipart 缺少 part/格式错误、上传超限、404、405、415、业务异常、鉴权与访问拒绝、数据访问和未知异常；未知异常仅服务端记录，响应固定 `{"code":50001,"message":"系统繁忙，请稍后重试","data":null}`。
- `RequestIdFilter` 生成或接收受限 `X-Request-Id` 写入 MDC 与响应头；日志不打印密码或完整令牌。

## 模块边界与主责

| WBS | 模块 | 包 | 当前状态 | 主责 |
|:---|:---|:---|:---|:---|
| 1.3.1 | 用户与权限服务 | `auth`、`user` | 认证纵切已实现；公开学员自助注册已落地（2026-12-26）；其余用户管理等待后续 | 王浩天 |
| 1.3.2 | 课程与资源服务 | `course`、`resource` | 课程/章节/团队/选课 10 个 M1 接口、资源/分片上传/公告 18 个 M2 接口与留言板 3 个 M2 接口已实现；`CourseAccessService` 矩阵与 14 个 M2 集成用例（资源 6、公告 3、留言板 5）通过；资源删除事件对接 1.3.4 预览缓存驱逐 | 黄琦铮、陈宏宇 |
| 1.3.3 | 测试与成绩服务 | `exam`、`grade` | 已实现题库、组卷、测验、答卷、批改、发布与学员查分 17 个接口，成绩仅小测；5 个集成测试通过 | 朱家琦 |
| 1.3.4 | 文件转换与预览服务 | `preview` | 已实现 3 个预览接口（状态查询/发起/内容），`.docx/.pptx→PDF` 真实 LibreOffice 转换与 `.md` 原文接口；有界队列/单飞/重试/超时/进程树清理/PDF 校验/磁盘缓存；新增 29 个测试（含 3 个可选真实转换，已显式实跑通过）；无新增数据库表 | 王浩天 |
| 公共底座 | 响应/异常/安全/迁移/文档 | `common`、`config` | D3 已落地 | 王浩天牵头 |

技术依据见[项目启动会纪要暨技术路线决议 v1.3 修订稿](<../deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)与[需求确认记录 v1.1 修订稿](<../deliverables/SPM-8/requirements/SPM-8 需求确认记录.md>)（两修订稿待组会追认，已发布基线为 v1.2 / v1.0）。
