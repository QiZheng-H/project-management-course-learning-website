# API 契约（docs/api）

> **状态：v1.4.0（2026-12-31，王浩天 1.3.4 文件转换与在线预览 3 个操作新增；最终回归中修正错误响应枚举后，YAML 解析、后端契约一致性测试与 Redocly CLI 2.94.0 `minimal` 校验均通过）。** 以 [openapi-v1.yaml](openapi-v1.yaml) 为唯一事实来源。当前契约共 **55 个操作**：M1 31 个保持 `implemented`（认证与账户 4 + 课程与选课 4 + 教师课程内容 6 + 1.3.3 在线测验与成绩 17），M2 资源与公告 **18 个**（资源 12 + 公告 6），课程留言板 **3 个**（列表、发表/回复、删除），本次新增资源在线预览 **3 个**（查询状态、发起转换、读取预览内容），全部 `implemented`。变更记录见 [CHANGELOG.md](CHANGELOG.md)。

## 文件

| 文件 | 说明 |
|:---|:---|
| `openapi-v1.yaml` | OpenAPI 3.0.3 契约：路径、方法、`operationId`、请求/响应 schema、必填/可空、示例、错误响应、鉴权、`x-implementation-status`、`x-required-roles` |
| `README.md` | 本说明：实现矩阵、约定、错误码、校验方式与边界 |
| `CHANGELOG.md` | 契约版本变更记录；D3 v1.0.0 → 2026-12-26 v1.1.0（注册、1.3.3 实现同步）→ 2026-12-27 v1.2.0（M2 资源/公告 18 操作）→ 2026-12-31 v1.3.0（M2 留言板 3 操作）→ 2026-12-31 v1.4.0（M2 在线预览 3 操作） |

## 实现状态矩阵

### 已实现（实际可调用）

| 方法 | 路径 | 权限 | 说明 |
|:---|:---|:---|:---|
| `POST` | `/api/v1/auth/register` | 公开 | 学员自助注册（2026-12-26）：`RegisterRequest` 含 `username/password/displayName`；用户名以字母开头、4–32 位字母/数字/下划线（保存转小写），密码 8–64 位可见 ASCII 且含字母与数字、不允许空白，展示名去首尾空白后 1–100 字符；创建 `STUDENT` 账号（BCrypt 密码）并绑定唯一 `STUDENT` 角色，返回 201 与 `UserInfoResponse`（不含 token）；用户名重复（忽略大小写）返回 409 / 40901 |
| `POST` | `/api/v1/auth/login` | 公开 | 用户名/密码登录，返回 JWT 与含角色的用户信息 |
| `GET` | `/api/v1/auth/me` | 任意已登录角色 | 必需 `Authorization: Bearer <token>`；返回当前真实用户及角色 |
| `GET` | `/api/v1/auth/admin/access-check` | `ADMIN` | D3 方法级权限探针；学员/教师返回 403，管理员返回真实身份；不是 M1 业务接口 |
| `GET` | `/api/v1/courses` | 任意已登录角色 | 分页浏览课程；`ADMIN` 全部，`TEACHER` 仅所属教学团队课程，`STUDENT` 仅 `PUBLISHED` 课程；关键字匹配标题或课程编码 |
| `POST` | `/api/v1/courses` | `TEACHER` / `ADMIN` | 创建 `DRAFT` 课程；课程编码忽略大小写唯一；TEACHER 创建时服务端自动登记 `LEAD_TEACHER` |
| `GET` | `/api/v1/courses/{courseId}` | 任意已登录角色 | 返回课程、树形章节与教学团队；学员仅在已发布且本人已选时可见，且只返回已发布章节 |
| `PUT` | `/api/v1/courses/{courseId}` | `TEACHER` / `ADMIN` | 全量编辑课程基本信息与 `DRAFT/PUBLISHED/ARCHIVED` 状态；仅课程负责人或 ADMIN |
| `POST` | `/api/v1/courses/{courseId}/chapters` | `TEACHER` / `ADMIN` | 新增章节；`parentId` 必须是同课程章节；课程负责人或 ADMIN |
| `PUT` | `/api/v1/courses/{courseId}/chapters/{chapterId}` | `TEACHER` / `ADMIN` | 全量编辑章节；不能把章节设为自身或后代，跨课程父子关系按 404/422 拒绝 |
| `DELETE` | `/api/v1/courses/{courseId}/chapters/{chapterId}` | `TEACHER` / `ADMIN` | 删除章节及整个后代子树；子树中存在 `PUBLISHED` 章节返回 409 |
| `PUT` | `/api/v1/courses/{courseId}/teaching-team` | `TEACHER` / `ADMIN` | 全量替换教学团队；成员必须是启用的 TEACHER 且至少一名 `LEAD_TEACHER`；仅现负责人或 ADMIN |
| `POST` | `/api/v1/enrollments` | `STUDENT` | 以登录学员身份选已发布课程；不接收学员 ID；重复选课 409 / 40901 |
| `GET` | `/api/v1/enrollments/me` | `STUDENT` | 仅返回登录学员本人的有效选课，按选课时间倒序分页 |
| `GET` | `/api/v1/questions` | `TEACHER` / `ADMIN` | 题库分页查询；按教学团队课程范围过滤，支持题型与题干关键字 |
| `POST` | `/api/v1/questions` | `TEACHER` / `ADMIN` | 新增选择题或简答题，校验选项、正确答案与默认分值 |
| `PUT` | `/api/v1/questions/{questionId}` | `TEACHER` / `ADMIN` | 全量编辑题目；已固化试卷保留快照，进行中答卷引用时限制改题型/选项 |
| `DELETE` | `/api/v1/questions/{questionId}` | `TEACHER` / `ADMIN` | 软归档题目为 `ARCHIVED`，重复归档幂等 |
| `POST` | `/api/v1/questions/import` | `TEACHER` / `ADMIN` | 上传 `.xlsx` 批量导入题库，逐行校验并返回成功/失败明细 |
| `POST` | `/api/v1/papers/assemble` | `TEACHER` / `ADMIN` | 按题量、目标总分与 `QUESTION_COUNT` / `SCORE` 比例组卷并固化快照 |
| `GET` | `/api/v1/papers/{paperId}` | `TEACHER` / `ADMIN` | 查看固化试卷、参考答案与比例复算结果 |
| `GET` | `/api/v1/exams` | 任意已登录角色 | 测验分页；学员只看已选且已发布课程的 `ACTIVE` 测验，教师只看所属教学团队课程，管理员看全部 |
| `POST` | `/api/v1/exams` | `TEACHER` / `ADMIN` | 引用同课程已固化试卷创建 `DRAFT` 测验 |
| `PATCH` | `/api/v1/exams/{examId}/status` | `TEACHER` / `ADMIN` | 发布或关闭测验，仅允许 `DRAFT → ACTIVE → CLOSED` |
| `GET` | `/api/v1/exams/{examId}/attempts` | `TEACHER` / `ADMIN` | 分页查看已提交答卷与成绩状态，可按待批改/待发布/已发布筛选 |
| `POST` | `/api/v1/exams/{examId}/attempts` | `STUDENT` | 学员开始或继续答题；仅本课程有效选课学员且测验在作答窗口内 |
| `POST` | `/api/v1/attempts/{attemptId}/submit` | `STUDENT` | 本人交卷；选择题服务端自动评分，简答题进入 `PENDING_REVIEW`，重复提交幂等 |
| `GET` | `/api/v1/attempts/{attemptId}/review` | `TEACHER` / `ADMIN` | 查看答卷快照、学员答案、逐题评分与成绩汇总 |
| `PUT` | `/api/v1/attempts/{attemptId}/answers/{answerId}/grade` | `TEACHER` / `ADMIN` | 简答题评分或发布前改分，写入 `grading_audit_log` |
| `POST` | `/api/v1/exams/{examId}/grades/publish` | `TEACHER` / `ADMIN` | 教师确认发布成绩，可全部或按 `attemptIds` 发布并留痕 |
| `GET` | `/api/v1/grades/me` | `STUDENT` | 仅查询本人已发布的在线小测验成绩；未发布记录不在列表、计数或字段中泄露 |

### M2 黄琦铮 1.3.2 新增（全部已实现）

| 方法 | 路径 | 权限 | 说明 |
|:---|:---|:---|:---|
| `GET` | `/api/v1/resources/policy` | 任意已登录角色 | 上传策略：默认白名单 `.docx/.pptx/.md`、单文件 50 MiB、分片 5 MiB；均可通过环境变量配置，Q-01 未回填前为工程默认值 |
| `GET` | `/api/v1/resources` | 任意已登录角色 | 指定 courseId 分页查询；教师/ADMIN 可用 keyword/status 过滤全部状态，学员只返回 PUBLISHED（不能借 status 看草稿/归档） |
| `POST` | `/api/v1/resources` | `TEACHER` / `ADMIN` | multipart 直传（courseId/title/description/file），成功创建 DRAFT 资源；扩展名白名单、大小、OOXML 容器、UTF-8 Markdown 校验失败 422 |
| `GET` | `/api/v1/resources/{resourceId}` | 任意已登录角色 | 资源详情；教师/ADMIN 全状态，学员仅已选且 PUBLISHED 课程的 PUBLISHED 资源 |
| `PUT` | `/api/v1/resources/{resourceId}` | `TEACHER` / `ADMIN` | 全量编辑标题/描述/状态；仅本课程教学团队成员或 ADMIN；不改文件与哈希 |
| `DELETE` | `/api/v1/resources/{resourceId}` | `TEACHER` / `ADMIN` | 删除元数据；无其它资源引用同一 SHA-256 blob 时清理物理文件，下载链接随即失效 |
| `GET` | `/api/v1/resources/{resourceId}/download` | 任意已登录角色 | 受 JWT + 资源可见性保护的二进制附件流；Content-Disposition 使用清理后的原始文件名，不暴露服务器路径 |
| `POST` | `/api/v1/resource-uploads` | `TEACHER` / `ADMIN` | 分片初始化/续传/秒传：提交 courseId/title/fileName/fileSize/sha256；同上传人相同指纹复用 UPLOADING 会话并返回已有分片；已有可用 blob 则直接创建新 DRAFT 资源并返回 COMPLETED |
| `GET` | `/api/v1/resource-uploads/{uploadId}` | `TEACHER` / `ADMIN` | 仅上传人或 ADMIN 查询状态：uploadedParts、uploadedBytes、chunkSize、totalParts、resourceId |
| `PUT` | `/api/v1/resource-uploads/{uploadId}/parts/{partNumber}` | `TEACHER` / `ADMIN` | 上传/重试一个分片（multipart file），partNumber 从 1；每片大小由服务端校验，重复同号覆盖，返回最新 uploadedParts |
| `POST` | `/api/v1/resource-uploads/{uploadId}/complete` | `TEACHER` / `ADMIN` | 合并已齐分片并校验总大小、整体 SHA-256、内容容器与解压限制；通过才写入 blob 并创建 DRAFT 资源；缺片/篡改/非法文件 422 不留残缺资源；重复调用幂等 |
| `DELETE` | `/api/v1/resource-uploads/{uploadId}` | `TEACHER` / `ADMIN` | 取消 UPLOADING 会话并清理分片文件；重复取消幂等，已完成 409；上传人或 ADMIN |
| `GET` | `/api/v1/announcements` | 任意已登录角色 | 指定 courseId 分页；教师/ADMIN 可传 status，学员只返回 PUBLISHED；pinned DESC，其后按发布/更新时间、id 倒序 |
| `POST` | `/api/v1/announcements` | `TEACHER` / `ADMIN` | 新建公告；status 可省略默认 DRAFT，pinned 可选默认 false；直接 PUBLISHED 时写 publishedAt；仅本课程教学团队成员或 ADMIN |
| `GET` | `/api/v1/announcements/{announcementId}` | 任意已登录角色 | 公告详情；教师/ADMIN 全状态，学员仅可见 PUBLISHED 公告，其它 404 |
| `PUT` | `/api/v1/announcements/{announcementId}` | `TEACHER` / `ADMIN` | 全量更新标题/内容/status/pinned；保持 PUBLISHED 不刷新发布时间，非 PUBLISHED 清空 publishedAt；仅团队成员或 ADMIN |
| `DELETE` | `/api/v1/announcements/{announcementId}` | `TEACHER` / `ADMIN` | 删除课程公告（物理删除）；仅团队成员或 ADMIN |
| `PATCH` | `/api/v1/announcements/{announcementId}/pin` | `TEACHER` / `ADMIN` | 仅切换 pinned 与更新时间，不改发布状态/publishedAt；草稿置顶不会向学员显示，发布后才在列表顶部 |

### M2 留言板 1.1.6（陈宏宇，全部已实现，MVP 单层回复模型）

| 方法 | 路径 | 权限 | 说明 |
|:---|:---|:---|:---|
| `GET` | `/api/v1/messages` | 任意已登录角色（仅课程可见者） | 指定 `courseId` 分页查询；`page` 默认 1、`size` 默认 10 最大 100；`total` 只统计主留言。主留言按发表时间倒序、内嵌全部回复（按发表时间升序）；回复的 `replies` 恒为空数组。仅 ADMIN、本课程教学团队、已选且 PUBLISHED 课程的学员可见，其他已登录用户 404 / 40401；DRAFT 课程对学员不可见 |
| `POST` | `/api/v1/messages` | 任意已登录角色（仅课程可见者） | 发表主留言（`parentId` 省略或 null）或回复同课程的一条主留言（`parentId` 非空，仅一层）；`content` 去首尾空白后 1–1000 字符。作者、审计人一律取自登录令牌，请求中 `authorId` 等未声明字段忽略。父留言不存在/跨课程/本身是回复返回 400 / 40001；成功 201 返回含 `authorDisplayName` 的 `MessageData`；课程不可见 404 |
| `DELETE` | `/api/v1/messages/{messageId}` | 任意已登录角色（作者本人或课程管理者） | 作者本人可删自己的留言；ADMIN 或本课程负责人（`LEAD_TEACHER`，`CourseAccessService.canManageCourse`）可删本课程任意留言；课程可见但无权限者删他人留言 403 / 40301；留言不存在或课程不可见 404 / 40401。物理删除，主留言级联删除同课程回复；成功返回 `{messageId, deleted:true}` |

### M2 文件转换与在线预览 1.3.4（王浩天，全部已实现）

| 方法 | 路径 | 权限 | 说明 |
|:---|:---|:---|:---|
| `GET` | `/api/v1/resources/{resourceId}/preview` | 任意已登录角色（与下载相同的数据可见性） | 查询当前用户可见资源的预览状态，无副作用；状态含排队、转换中、就绪（Office PDF / Markdown）、失败；不可见资源 404，不支持的类型 422 / 42202；失败时返回稳定失败码与用户安全提示，不暴露内部路径/命令输出 |
| `POST` | `/api/v1/resources/{resourceId}/preview` | 任意已登录角色（与下载相同的数据可见性） | 发起或加入同一资源的转换（同资源单飞去重）；排队/转换中返回 202，已是终态或 Markdown 立即返回 200；队列满 503 / 50301；转换器不可用 503 / 50302；源文件无法转换 422 / 42203，超源限制 422 / 42204 |
| `GET` | `/api/v1/resources/{resourceId}/preview/content` | 任意已登录角色（与下载相同的数据可见性） | 预览就绪后读取内容：Markdown 返回 `text/markdown; charset=utf-8` 原文（`nosniff`、`private, no-store`、`CSP: default-src 'none'; sandbox`）；Office（`.docx/.pptx`）返回 `application/pdf`（inline）。未就绪 409 / 40902，转换失败 409 / 40903；资源不可见 404；不允许缓存被当作公有内容 |

此外，`GET /actuator/health` 已由 Actuator 实现并可公开访问（返回 `{"status":"UP"}`），它不在 `/api/v1` 下、不套用业务统一响应体，因此不列入本 OpenAPI 的 `paths`。运行时 SpringDoc 扫描应用控制器（认证与用户、课程与选课、资源与分片上传、公告、课程留言板、题库、测验、成绩、在线预览），展示**55 个**已注册业务接口，不展示 Actuator 与测试控制器。

> **范围边界：** M1 的 31 个操作、M2 黄琦铮 1.3.2 的 18 个资源/公告操作、陈宏宇 1.3.2 的 3 个留言板 MVP 操作与王浩天 1.3.4 的 3 个文件转换/在线预览操作均已实现（55/55）。前端学员端已包含注册、课程浏览/选课、资源区（含在线预览）、公告栏、在线测验/成绩与留言板页面；教师端包含资源/公告/留言管理、题库/测验与资源在线预览；管理员端包含全部课程、题库与组卷、测验与成绩、只读成绩查询页面。文件转换/在线预览已支持 `.docx/.pptx` 经 LibreOffice Headless 转 PDF 并由 `pdfjs-dist` 按页渲染、`.md` 经 `markdown-it`+`DOMPurify` 安全渲染；`.doc/.ppt` 不在默认支持范围。留言板不提供独立教师管理页、多级嵌套回复、审批、敏感词、点赞或附件，教师/管理员复用同一删除接口。R04 的预览目标已由 1.3.4 实现；真实浏览器三角色人工走查已完成。按 [M2 本地收尾范围与验收口径](../acceptance/M2-local-scope-decision.md)，本次不部署，自动化 E2E、Linux/Docker 内 LibreOffice 运行与正式验收签字不列为本地收尾阻塞，也不表述为已完成。

## 统一约定

- **前缀与格式**：`/api/v1`，REST 风格 + JSON（UTF-8）。本地 `servers` 使用相对 URL `/`，浏览器经 Vite 开发代理访问 `http://localhost:8080`；生产经 Nginx 同源反向代理。
- **统一响应**：`{"code": 0, "message": "success", "data": {...}}`；业务失败使用非零 `code` 且 HTTP 状态码一致，`data` 为 `null`。响应体不返回堆栈、SQL、表名或内部异常消息。响应头 `X-Request-Id` 用于服务端日志关联。
- **鉴权**：全局 `bearerAuth`（HTTP Bearer/JWT）；仅注册、登录与健康检查公开。未登录/无效令牌 401；已登录但角色入口不符，或在可见资源上细粒度权限不足返回 403；资源不存在或按数据范围不可见返回 404（B-05 最终口径，由课程模块 `CourseAccessService` 统一实现并纳入矩阵测试）。各操作 `x-required-roles` 给出角色约束，数据级范围在描述中说明。
- **分页**：统一 `data = {records, total, page, size}`；`page` 从 1、`size` 默认 10、最大 100；`total` 为满足条件的总记录数。
- **时间**：东八区 `Asia/Shanghai`，ISO 8601 带偏移，例如 `2026-12-17T15:30:00+08:00`；不返回无时区歧义的本地字符串。
- **分数**：十进制 `DECIMAL(8,2)`，最多两位小数，OpenAPI `number/double`。只涉及在线小测验的客观分、主观分、总分与试卷满分。
- **示例**：每个接口/数据 schema 带请求、响应或字段示例；示例中的 ID、JWT 与账号均为本地演示样例，不是真实密钥。

## 错误码（契约与后端枚举一致）

| code | HTTP | 含义 | 当前是否已在运行代码使用 |
|---:|---:|---|---|
| 0 | 200/201 | success | 是 |
| 40001 | 400 | 参数校验失败 | 是 |
| 40002 | 400 | 请求体缺失、JSON 格式或参数类型错误 | 是 |
| 40101 | 401 | 未登录、令牌缺失/无效/过期、账号不可用 | 是 |
| 40102 | 401 | 登录失败：用户名或密码错误（不区分账号是否存在） | 是 |
| 40301 | 403 | 已登录但角色/数据范围不允许 | 是 |
| 40401 | 404 | 资源不存在或按数据范围不可见 | 是 |
| 40501 | 405 | HTTP 方法不支持 | 是 |
| 40901 | 409 | 资源状态或唯一性冲突 | 是（注册用户名重复、课程编码重复、重复选课、删除已发布章节子树、非法测验状态迁移、重复答卷唯一性、已发布后改分、已完成上传会话取消/继续上传分片等） |
| 40902 | 409 | 预览内容尚未就绪 | 是（`PREVIEW_NOT_READY`：转换排队/进行中或未发起） |
| 40903 | 409 | 预览转换失败 | 是（`PREVIEW_FAILED`：稳定失败码对应超时、转换器失败、输出无效等，仅返回安全提示） |
| 41501 | 415 | Content-Type 不支持 | 是 |
| 42201 | 422 | 业务规则校验失败 | 是（课程章节成环、教学团队缺少负责人或包含非启用 TEACHER 账号、比例无解、超出题目满分、对选择题人工给分、资源超限/非法 OOXML/坏 UTF-8 Markdown、分片缺失或整体 SHA-256 不一致等） |
| 42202 | 422 | 资源类型不支持在线预览 | 是（`PREVIEW_UNSUPPORTED_TYPE`：仅 `.docx/.pptx/.md`） |
| 42203 | 422 | 预览源文件无效 | 是（`PREVIEW_SOURCE_INVALID`：源文件不可读/内容校验失败） |
| 42204 | 422 | 预览源文件超限 | 是（`PREVIEW_SOURCE_TOO_LARGE`：超过 `SPM_PREVIEW_MAX_SOURCE_BYTES`） |
| 50301 | 503 | 预览转换队列已满 | 是（`PREVIEW_QUEUE_FULL`：有界队列拒绝新任务） |
| 50302 | 503 | 预览转换器不可用 | 是（`PREVIEW_CONVERTER_UNAVAILABLE`：LibreOffice 未配置或无法启动） |
| 50001 | 500 | 系统异常（仅通用提示） | 是 |

## 关键业务规则（M1 与 M2 资源/公告/留言板/在线预览已按契约实现）

1. **题型与自动评分**：在线小测验只有 `CHOICE`、`SHORT_ANSWER`。`CHOICE` 交卷由服务端自动评分；当前契约按选项集合完全一致整题得满分，否则 0 分，不设部分分（Q-02 后续若确认部分分，须升版契约）。`SHORT_ANSWER` 只能 `PENDING_REVIEW` 或 `MANUALLY_GRADED`，不得自动给分、不得计入可发布总分直到全部批改。
2. **成绩三态与发布**：`PENDING_REVIEW`（待批改）→ `PENDING_PUBLISH`（待教师确认发布）→ `PUBLISHED`（已发布）。无简答题的小测交卷后直接进入 `PENDING_PUBLISH`，仍不向学员返回成绩。只有教师确认发布（`POST /exams/{examId}/grades/publish`）后，`GET /grades/me` 才返回本人 `PUBLISHED` 记录；未发布记录在列表、计数和字段中均不泄露。发布前改分写审计日志，已发布后禁止直接改分（409）。
3. **提交幂等**：`UNIQUE(exam_id, student_id)` 与唯一成绩约束保证不重复创建、不重复评分；重复提交返回首次交卷的相同回执，不包含任何分数。
4. **题库批量导入**：`POST /questions/import` 使用 `.xlsx` multipart，同步逐行校验并返回 `QuestionImportResult`（批次 ID、状态 `COMPLETED/PARTIAL/FAILED`、成功/失败行数、行号/列名/原因/原值）。部分有效时仅有效行入库，错误行不入库；无有效行返回 `FAILED` 也保留错误明细，不静默丢弃脏数据。具体模板列名待 Q-04 冻结，请求/响应结构已在契约中固定。
5. **比例组卷与快照**：`POST /papers/assemble` 接受总题量、目标总分与 `QUESTION_COUNT` / `SCORE` 口径的题型比例规则；同一口径下比例之和为 1，返回实际比例与 `satisfied` 复算结果。组卷成功即固化 `paper_question` 题干/选项/答案/分值快照，后续题库修改不影响历史试卷、答卷与成绩；无解时 422 不创建残缺试卷。
6. **教师批改留痕**：`PUT /attempts/{attemptId}/answers/{answerId}/grade` 只允许简答题；首次给分写 `SHORT_ANSWER_GRADED`，发布前改分必须提供原因并写 `SHORT_ANSWER_REGRADED`（旧值/新值/操作人/时间），全部批改完成后转为 `PENDING_PUBLISH`，不会自动发布。
7. **课程与角色范围**：课程列表/详情由 `CourseAccessService` 按实时数据范围裁剪；`ADMIN` 全课程，`TEACHER` 仅教学团队所属，`STUDENT` 仅 `PUBLISHED`。普通团队教师可维护本课程题目/试卷并查看课程，但课程信息和教学团队只有 `LEAD_TEACHER`/`ADMIN` 可写；越出团队范围统一按 404，不泄露课程是否存在。
8. **章节树与删除**：`chapters` 以 `parentId` 构树，服务端按父级、`sortOrder`、`id` 深度优先返回；新增/更新拒绝跨课程父章节，更新拒绝把自己挂到自身或后代（422 / 42201）。删除会连同整个后代子树；子树中任一章为 `PUBLISHED` 时返回 409 / 40901，先改为草稿才能删除；学员端详情只返回 `PUBLISHED` 章节。
9. **选课与审计**：选课操作人/学员 ID 只来自登录态，不接收请求体越权指定；仅 `STUDENT` 可为本人选 `PUBLISHED` 课程，重复选课由预检与 `UNIQUE(course_id, student_id)` 双重保证 409。课程/章节/团队写入的 `created_by`、`updated_by` 均取当前登录用户，不信任前端传入。
10. **教学团队**：全量替换，成员必须为启用的 `TEACHER` 账号（用户模块只读账号摘要校验，跨模块不直读 `sys_user*`），至少一名 `LEAD_TEACHER`；更新后权限立即按数据库事实重算，不缓存旧角色。
11. **资源可见性与权限**：`resource` 默认 DRAFT，只有 PUBLISHED 对学员可见/可下载；列表、详情、下载均由 `CourseAccessService` 判定课程范围，学员必须已选且课程 PUBLISHED。本课程教学团队任一人（`canTeach`）与 ADMIN 可直传/分片上传、编辑、删除资源；学员写接口 403，外团队/不可见资源 404。
12. **资源文件安全与存储**：文件本体只存 `SPM_STORAGE_ROOT` 下，按小写 SHA-256 的内容寻址 blob（`blobs/<前2位>/<sha256>`），数据库仅保存相对 `storage_key` 和元数据；原始文件名清理路径/控制字符并仅用于展示与下载头。默认白名单 `.docx/.pptx/.md`、50 MiB、5 MiB 分片；这些是 Q-01 未回填前的工程默认值（可配置，且被 [M2 本地收尾范围与验收口径](../acceptance/M2-local-scope-decision.md) 采纳为本地口径），不得表述为教师确认值。零字节、扩展名不符、伪装/损坏 OOXML、缺少必要容器部件、ZIP 解压超限/条目过多、非 UTF-8 Markdown 均 422 / 42201，不落元数据。
13. **分片、断点续传与秒传**：初始化携带 fileSize/sha256；同一上传人/课程/文件名/大小/SHA-256/分片配置再次初始化时复用 UPLOADING 会话并返回已有 `uploadedParts`，前端只补缺失分片。分片编号 1..totalParts，服务端校验每片字节数（最后一片为余数）；重复上传同编号幂等覆盖。`complete` 再校验分片齐全、总大小、整体 SHA-256、容器/内容上限，全部通过才合并到 blob 并创建 DRAFT；缺片、哈希失败、非法文件 422 且不留残缺资源。相同 SHA-256/大小/扩展名已有可用 blob 时直接创建新的 DRAFT 资源元数据并复用物理 blob（秒传）；共享 blob 只有最后一个引用删除时才清理。上传会话只允许上传人或 ADMIN 访问，取消/完成状态迁移规则见契约。
14. **公告发布与置顶**：公告有 DRAFT/PUBLISHED/ARCHIVED；首次发布（或撤回/归档后再次发布）写 `publishedAt`，保留 PUBLISHED 的编辑不刷新它，非 PUBLISHED 时清空；数据库 CHECK 再保证二者成对。`pinned` 只影响排序（pinned DESC，然后按发布时间/更新时间倒序、id 倒序），置顶草稿仍不对学员显示。学员仅见已选且 PUBLISHED 课程的 PUBLISHED 公告，不能借 status 访问草稿/归档；教师/ADMIN 可维护本课程全部公告。删除为物理删除。
15. **课程留言板（1.1.6）**：留言属于某门课程，作者只取自 JWT 登录主体（`MessageCreateRequest` 无 `authorId` 字段），`created_by`/`updated_by` 同为当前用户。列表与发表仅课程可见者（由 `CourseAccessService` 统一判定，与课程/资源/公告同口径）：ADMIN、本课程教学团队、已选且 PUBLISHED 课程的学员；其他已登录用户统一 404，不泄露课程/留言是否存在，DRAFT 课程对学员不可见。回复仅一层：`parentId` 必须指向同课程主留言，回复本身不能再作为父留言；数据库以 `UNIQUE(id, course_id)` 与复合外键 `(parent_id, course_id)` 双重保证同课程。主留言分页倒序并内嵌全部回复（升序），`total` 仅统计主留言；回复与主留言均展示作者显示名（账号摘要缺失时回退 `用户 #<id>`）。删除：作者本人可删；ADMIN 或课程负责人（`LEAD_TEACHER`，`canManageCourse`）可删本课程任意留言；课程可见但既非作者又无管理权限者 403；不存在或不可见 404。物理删除，主留言删除时同课程回复级联删除。不提供编辑、多级回复、审批、敏感词、点赞、附件或独立教师管理页。
16. **文件转换与在线预览（1.3.4）**：预览入口与下载复用相同的数据范围判定（学员必须已选且课程/资源 PUBLISHED；教师限所属团队；ADMIN 全部），未登录 401、不可见 404。仅支持 `.docx/.pptx` 与 `.md`；Office 文件由真实 LibreOffice Headless 外部进程转换为 PDF（每次独立工作目录/用户配置，超时或取消清理进程树），不引入 JVM 内转换库；转换在有界线程池异步执行，同资源单飞去重，状态 `QUEUED → CONVERTING → READY/FAILED`。输出 PDF 校验 `%PDF-`、`%%EOF`、`startxref`、页数与大小；失败提示不包含服务器路径、命令或 stderr。缓存键含资源 ID、资源 SHA-256、转换器版本与格式版本（`sha256(resourceId|resourceSha256|converterId|pdf-v1)`），缓存与临时目录位于 `SPM_PREVIEW_CACHE_ROOT`/`SPM_PREVIEW_WORK_ROOT`（默认 `./data/preview`、`./data/preview-work`，非 Web 目录）；资源删除或新版本发布驱逐旧缓存。预览不新增数据库表/Flyway 迁移，任务状态在 JVM 内存中，重启后重试；单实例设计，多实例需独立 work-root 或后续外部任务表。`.doc/.ppt` 默认不支持（422/42202），不得把 D4 预研或原文件下载等同于已实现全格式在线预览。Markdown 后端只返回原文和隔离响应头，前端 `markdown-it`（`html:false`）+`DOMPurify` 白名单净化后渲染；PDF 由 `pdfjs-dist` 按页 canvas 渲染，worker 本地打包不依赖 CDN。已完成真实浏览器三角色人工走查（详见 [M2 在线预览系统测试记录](../acceptance/M2-online-preview-system-test.md)）；按 [M2 本地收尾范围与验收口径](../acceptance/M2-local-scope-decision.md)，自动化 E2E 与 Linux/Docker 实际转换不列为本次本地收尾阻塞，保留为未来部署前检查项。
17. **审计与范围之外**：资源/公告/留言的 `created_by`/`updated_by` 均取当前登录用户；上传会话记录 uploader_id 与 finishedAt，表审计字段不信任前端。不设计期末成绩、加权总评、预警、退选课、邮件通知，也不设计成绩导入、汇总统计、导出。留言板已按 MVP 落地（见第 15 条），文件转换/在线预览已按 1.3.4 落地（见第 16 条）；学员资源区页面、公告栏学员页面（1.1.7 朱文清）与管理员四个业务页面均已交付真实接口页面，不再保留待实现业务菜单。下载原文件是 R04 的正常能力，与在线预览并存；`.doc/.ppt` 仍不在默认支持范围。

## 校验方式与运行时文档

已实际执行（Redocly CLI `2.94.0`，工作区临时工具缓存，不写入前端依赖；最终回归修正错误响应枚举后重跑）：

```powershell
npm exec --yes --package=@redocly/cli@2.94.0 -- redocly lint docs/api/openapi-v1.yaml --extends=minimal
# 结果：valid；无 warning/error，退出码 0
```

本轮运行时端点（启动后端后）：

- Swagger UI：`http://localhost:8080/swagger-ui.html`（或 `/swagger-ui/index.html`）
- OpenAPI JSON：`http://localhost:8080/v3/api-docs`
- 健康检查：`http://localhost:8080/actuator/health`

运行时 SpringDoc 包含已注册的 **55 个**业务接口，与 OpenAPI 中 `implemented` 操作一一对应（`InfrastructureIntegrationTest` 断言，并断言 `operationId` 与 `implemented` 标记均为 55、无 `pending` 残留）；`openapi-v1.yaml` 无待实现操作。修改契约须提前 1 天公告并同步前后端代码、测试、ER 与迁移；`V1` 冻结后不可直接手改，后续共享表结构从 `V6` 起编号（`V4` 已用于 M2 资源/公告迁移，`V5` 已用于课程留言板迁移，1.3.4 预览不新增表）。

详细技术依据见[项目启动会纪要暨技术路线决议 v1.3 修订稿](../../deliverables/SPM-8/kickoff/SPM-8%20项目启动会纪要暨技术路线决议.md) 4.4 节与[需求确认记录 v1.1 修订稿](../../deliverables/SPM-8/requirements/SPM-8%20需求确认记录.md)；两修订稿待组会追认，已发布基线为 v1.2 / v1.0。
