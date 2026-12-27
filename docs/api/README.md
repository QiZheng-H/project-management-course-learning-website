# API 契约（docs/api）

> **状态：v1.1.0（2026-12-27 实现状态同步；契约修订稿待组会追认），Redocly 校验通过。** 以 [openapi-v1.yaml](openapi-v1.yaml) 为唯一事实来源。当前契约共 **31 个操作**，**全部 31 个已实现**（认证与账户 4 个 + 1.3.2 课程与选课 4 个 + 教师课程内容 6 个 + 1.3.3 在线测验与成绩 17 个），无 `pending-m1` 操作。变更记录见 [CHANGELOG.md](CHANGELOG.md)。

## 文件

| 文件 | 说明 |
|:---|:---|
| `openapi-v1.yaml` | OpenAPI 3.0.3 契约：路径、方法、`operationId`、请求/响应 schema、必填/可空、示例、错误响应、鉴权、`x-implementation-status`、`x-required-roles` |
| `README.md` | 本说明：实现矩阵、约定、错误码、校验方式与边界 |
| `CHANGELOG.md` | 契约版本变更记录；D3 初始 v1.0.0，2026-12-26 v1.1.0 修订稿与 1.3.3 实现状态同步，2026-12-27 1.3.2 实现状态同步 |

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

此外，`GET /actuator/health` 已由 Actuator 实现并可公开访问（返回 `{"status":"UP"}`），它不在 `/api/v1` 下、不套用业务统一响应体，因此不列入本 OpenAPI 的 `paths`。运行时 SpringDoc 扫描应用控制器（认证与用户、课程与选课、题库、测验、成绩），展示上表 31 个已注册业务接口，不展示 Actuator 与测试控制器。

> **范围边界：** M1 的 31 个契约操作已全部实现。资源上传/公告/文件预览属于 R04/M2，尚未在本契约新增接口；`course` 与 `resource` 仍是同一 1.3.2 服务包下的后续范围，不能因课程 M1 接口已上线而宣称 M2 已完成。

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
| 40901 | 409 | 资源状态或唯一性冲突 | 是（注册用户名重复、课程编码重复、重复选课、删除已发布章节子树、非法测验状态迁移、重复答卷唯一性、已发布后改分等） |
| 41501 | 415 | Content-Type 不支持 | 是 |
| 42201 | 422 | 业务规则校验失败 | 是（课程章节成环、教学团队缺少负责人或包含非启用 TEACHER 账号、比例无解、超出题目满分、对选择题人工给分等） |
| 50001 | 500 | 系统异常（仅通用提示） | 是 |

## 关键业务规则（M1 已按契约实现）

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
11. **范围之外**：不设计期末成绩、加权总评、预警、退选课、资源上传/预览、邮件通知，也不设计成绩导入、汇总统计、导出。成绩只管理在线小测验（核定、发布、查询与核对）；R04/M2 另行补充契约版本。

## 校验方式与运行时文档

已实际执行（Redocly CLI `2.94.0`，工作区临时工具缓存，不写入前端依赖）：

```powershell
npm exec --yes --package=@redocly/cli@2.94.0 -- redocly lint docs/api/openapi-v1.yaml --extends=minimal
# 结果：valid；无 warning/error，退出码 0
```

本轮运行时端点（启动后端后）：

- Swagger UI：`http://localhost:8080/swagger-ui.html`（或 `/swagger-ui/index.html`）
- OpenAPI JSON：`http://localhost:8080/v3/api-docs`
- 健康检查：`http://localhost:8080/actuator/health`

运行时 SpringDoc 包含已注册的 31 个业务接口，与 OpenAPI 中 `implemented` 操作一一对应；`openapi-v1.yaml` 不再包含 `pending-m1` 操作。修改契约须提前 1 天公告并同步前后端代码、测试、ER 与迁移；`V1` 冻结后不可直接手改。

详细技术依据见[项目启动会纪要暨技术路线决议 v1.3 修订稿](../../deliverables/SPM-8/kickoff/SPM-8%20项目启动会纪要暨技术路线决议.md) 4.4 节与[需求确认记录 v1.1 修订稿](../../deliverables/SPM-8/requirements/SPM-8%20需求确认记录.md)；两修订稿待组会追认，已发布基线为 v1.2 / v1.0。
