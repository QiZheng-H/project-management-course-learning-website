# API 契约变更记录

> 接口变更须提前 1 天公告并同步契约、前后端代码、测试与相关数据库迁移；破坏性变更升版本或在评审同意后替换。

## v1.4.0 — 2026-12-31（王浩天 M2 / 1.3.4 文件转换与在线预览新增）

- 在 M1 31 个操作、M2 资源/公告 18 个操作与留言板 3 个操作之上，新增 **3 个资源在线预览操作**：`getResourcePreview`（`GET /api/v1/resources/{resourceId}/preview`，查询预览状态，无副作用）、`startResourcePreview`（`POST /api/v1/resources/{resourceId}/preview`，发起或加入转换；排队/转换中 202，终态或 Markdown 200）、`getResourcePreviewContent`（`GET /api/v1/resources/{resourceId}/preview/content`，Markdown 返回 `text/markdown; charset=utf-8`，Office 返回 `application/pdf` inline）。全部为 `x-implementation-status: implemented`，权限与下载相同（任意已登录且资源可见角色）；`info.version` 由 `1.3.0` 升为 `1.4.0`，契约累计 **55 个操作**，无待实现操作。
- 新增预览状态/内容模型与接口错误响应，新增 7 个错误码：`PREVIEW_NOT_READY`(40902/409)、`PREVIEW_FAILED`(40903/409)、`PREVIEW_UNSUPPORTED_TYPE`(42202/422)、`PREVIEW_SOURCE_INVALID`(42203/422)、`PREVIEW_SOURCE_TOO_LARGE`(42204/422)、`PREVIEW_QUEUE_FULL`(50301/503)、`PREVIEW_CONVERTER_UNAVAILABLE`(50302/503)；任务失败码含 `PREVIEW_TIMEOUT`、`PREVIEW_CONVERTER_FAILED`、`PREVIEW_OUTPUT_INVALID`、`PREVIEW_OUTPUT_UNAVAILABLE`、`PREVIEW_CONVERTER_UNAVAILABLE`、`PREVIEW_SOURCE_INVALID`，对外仅返回稳定码与安全提示。不修改既有路径、字段或响应语义。
- 支持范围：`.docx/.pptx` 经真实 LibreOffice Headless 外部进程转换 PDF 后返回供前端 `pdfjs-dist` 按页渲染；`.md` 返回原文由前端 `markdown-it`（`html:false`）+`DOMPurify` 严格白名单净化；`.doc/.ppt` 不在默认支持范围并返回 422/42202。不新增数据库表或 Flyway 迁移（最新仍为 V5）；转换任务状态在 JVM 内存中、缓存/临时目录位于 `SPM_PREVIEW_CACHE_ROOT`/`SPM_PREVIEW_WORK_ROOT`（默认 `./data/preview`、`./data/preview-work`），缓存键包含 `resourceId|resourceSha256|converterId|pdf-v1`，资源删除/新版本发布驱逐旧缓存，重启后重新发起。单实例设计，多实例需独立 work-root 或后续外部任务表。
- 转换安全与失败边界：外部转换进程每次独立工作目录/用户配置，超时或取消清理进程树；有界线程池异步执行、同资源单飞去重、按 `max-attempts` 重试；输出 PDF 校验 `%PDF-`、`%%EOF`、`startxref`、页数与大小。输入校验由既有资源上传门禁负责；非法/空/伪装 OOXML、超限队列/源文件及转换器不可用均稳定拒绝。Markdown 原文保留 XSS 负例，由前端清洗；后端响应提供 `nosniff`、`private, no-store`、`CSP: default-src 'none'; sandbox` 隔离头。合法但无可见内容的 OOXML 可能得到 1 页空白 PDF，此为已知限制。
- 文档与范围：`docs/api/README.md` 同步 v1.4.0、55 操作实现矩阵、错误码、预览业务规则与运行时契约；实现与验证记录见 [M2 在线预览系统测试记录](../acceptance/M2-online-preview-system-test.md)。真实 HTTP 端到端、真实 LibreOffice 转换（docx/pptx/超时/非法样例）、前端 type-check/build、真实浏览器三角色人工走查均已通过；按 [M2 本地收尾范围与验收口径](../acceptance/M2-local-scope-decision.md)，本项目不部署，自动化 E2E、Linux/Docker 运行、生产部署与正式验收签字不列为本次本地收尾阻塞，也不表述为已完成。
- 回归校验：后端全量 **89 个测试**（默认执行 86 个通过、3 个需要显式开启 `SPM_REAL_LIBREOFFICE_TEST=true` 的真实转换测试跳过；该 3 个在勾选本机 LibreOffice 后全部通过）；新增 `PreviewIntegrationTest`(6)、`PreviewQueueIntegrationTest`(3)、`PdfOutputValidatorTest`(9)、`PreviewCacheTest`(8)、`LibreOfficePreviewConverterRealTest`(3，可选) 及 `FakeOfficePreviewConverter`；`InfrastructureIntegrationTest` 由 52 更新为 55 并断言预览路径/契约一致。最终主线 `npm ci` 后前端 `npm run type-check` 与 `npm run build` 通过（1650 个模块，独立 pdf.js worker 本地打包），另以 32 个 Markdown XSS 负例实测。`openapi-v1.yaml` 在修正 `ErrorResponse.code` 枚举补齐 7 个预览错误码后，通过 YAML 解析、`InfrastructureIntegrationTest`（6 个测试）与 Redocly CLI 2.94.0 `lint --extends=minimal`（valid，0 warning/error）。

## v1.3.0 — 2026-12-31（陈宏宇 M2 / 1.3.2 留言板 1.1.6 MVP 新增）

- 在 M1 31 个操作与黄琦铮 M2 资源/公告 18 个操作之上，新增 **3 个课程留言板操作**：`listMessages`（`GET /api/v1/messages`，分页查询课程留言，主留言内嵌回复）、`createMessage`（`POST /api/v1/messages`，发表主留言或单层回复）、`deleteMessage`（`DELETE /api/v1/messages/{messageId}`，删除留言）。全部为 `x-implementation-status: implemented`、`x-required-roles: [STUDENT, TEACHER, ADMIN]`。
- 契约累计 **52 个操作**（M1 31 + M2 资源公告 18 + 留言板 3），无待实现操作；`info.version` 由 `1.2.0` 升为 `1.3.0`。新增 `Message*` Schema（`MessageData`、`MessageCreateRequest`、`MessageDeleteData`、`MessagePageData` 及三个响应包装）与路径参数 `MessageIdPath`、标签“课程留言板（M2 已实现）”；不修改任何既有路径、字段或响应语义。
- 新增 `V5__course_messages.sql`：`message` 表（`course_id`、`parent_id`、`author_id`、`content`、审计字段与时间），`CHECK` 约束内容去空白后非空且不超过 1000 字符；`UNIQUE(id, course_id)` 与复合外键 `(parent_id, course_id) → message(id, course_id)` 由数据库保证“回复必须属于同课程”；主留言删除时同课程回复级联删除。
- 权限与范围：作者一律取自登录令牌，不信任前端 `authorId`（未声明字段忽略）；列表、发表、回复仅课程可见者（ADMIN、本课程教学团队、已选且 `PUBLISHED` 课程的学员），其他已登录用户统一 404 / 40401；删除允许作者本人、或按 `CourseAccessService.canManageCourse` 判定的课程负责人（`LEAD_TEACHER`）与 ADMIN；课程可见但非作者且无管理权限者返回 403 / 40301；留言不存在或课程不可见返回 404。仅支持一层回复（`parentId` 必须指向同课程主留言，回复本身不能再作为父留言，否则 400 / 40001）。分页 `total` 只统计主留言，主留言倒序、回复升序内嵌。
- 明确不做：多级嵌套回复、审批、敏感词、点赞、附件、留言编辑、独立教师管理页；教师/管理员复用同一删除接口。学员端提供留言板 MVP 页面（课程下拉来自“我的已选课程”），路由/菜单由主智能体统一接入。学员资源区页面、文件转换/在线预览（1.3.4，王浩天）、公告栏学员前端（1.1.7，朱文清）仍不在本次范围，不得据 52 个接口宣称全组 M2 完成。
- 回归校验：后端全量 **60 个测试通过**（新增 `MessageBoardIntegrationTest` 5 个，覆盖未登录、非选课、发布/回复/分页、作者删除、非作者越权、负责人/管理员管理、同课程父留言校验、跨课程/不存在、参数校验、数据库约束与级联；`InfrastructureIntegrationTest` 增补 1 个契约/运行时一致性用例）；`InfrastructureIntegrationTest` 断言运行时路径与契约 52 个 implemented 操作一致；前端 `type-check`、`build` 通过；`openapi-v1.yaml` 已通过 YAML 解析；本分支未重跑 Redocly。

## v1.2.0 — 2026-12-27（黄琦铮 M2 / 1.3.2 资源与公告新增）

- 在 M1 31 个操作之上，新增黄琦铮分工的 **18 个 M2 操作**：课程资源 12 个（策略、列表、直传、详情、更新、删除、受保护下载；分片上传初始化、状态、分片、完成、取消）与课程公告 6 个（列表、创建、详情、更新、删除、置顶）。全部为 `x-implementation-status: implemented`。
- 契约累计 **49 个操作**（M1 31 + M2 黄琦铮 1.3.2 18），无待实现操作；`info.version` 由 `1.1.0` 升为 `1.2.0`。新增 `Resource*`、`Announcement*` Schema、四条路径参数；不修改任何既有路径、字段或响应语义。
- 新增 `V4__resources_and_announcements.sql`：`resource`、`resource_upload_session`、`resource_upload_part`、`announcement` 四张表。资源内容按 SHA-256 存 `SPM_STORAGE_ROOT`，数据库保存相对 storage_key 与元数据；公告 `published_at` 与 `PUBLISHED` 状态由应用和 CHECK 双重约束。
- 明确资源上传协议：应用默认 `.docx/.pptx/.md`、单文件 50 MiB、分片 5 MiB（Q-01 未回填前的工程默认值且可配置）；同一上传人相同指纹 init 复用 UPLOADING 会话并返回已有分片（断点续传），同 SHA/大小/扩展名已有 blob 时秒传；complete 全量校验大小/整体 SHA-256/内容后才创建 DRAFT 资源。资源/公告可见性继续由 `CourseAccessService` 统一判定；资源写操作为 `canTeach`，公告同理。
- 明确不做：学员资源区页面、在线预览/文件转换（1.3.4，王浩天）、公告栏学员页面（1.1.7，朱文清）、留言板（1.1.6）。下载原文件是正常资源能力，不替代未来必须实现的在线预览；不得将本次 49 个接口表述为全组 M2 全部完成。
- 合同澄清：仅 `GET /api/v1/resource-uploads...` 为分片上传会话独立前缀（避免 `/resources/{resourceId}/download` 与 `/resources/uploads/{uploadId}` 的路径模板歧义）；`PATCH /announcements/{id}/pin` 只改 pinned，不改变发布状态或 publishedAt；`DELETE` 为物理删除。
- 回归校验：后端全量 **54 个测试通过**（新增 `ResourceM2IntegrationTest` 6、`AnnouncementM2IntegrationTest` 3）；前端 `type-check`、`build` 通过；Redocly CLI 2.94.0 `lint --extends=minimal` 无 warning/error；真实 Chrome 冒烟通过教师资源分片断点续传、发布/下载与公告置顶发布，并以 student01 验证已发布数据可见。

## 1.3.2 实现同步 — 2026-12-27（契约版本仍为 v1.1.0）

- 将最后 10 个 `pending-m1` 操作更新为 `implemented`：课程与选课 4 个（分页浏览、查看详情、学员选课、我的选课）与教师课程内容 6 个（创建/编辑课程、章节增/改/删、全量更新教学团队）；所属标签同步改为“M1 已实现”。
- 契约共 **31 个操作全部 implemented**（认证与账户 4 + 1.3.2 课程与选课/教师课程内容 10 + 1.3.3 在线测验与成绩 17），无 `pending-m1`。操作路径、请求/响应 schema、必填/可空与示例均未变更，`info.version` 保持 `1.1.0`；本次只同步实现状态、范围说明与错误口径。
- 实现备注：`course` 模块提供课程/章节/教学团队/选课接口，最终实现并测试 B-05 `CourseAccessService`（含 `courseTitle` 只读增补）；教学团队校验经 `UserAccountService` 只读账号摘要完成，课程模块不直读 `sys_user*` 表。课程列表/详情、权限矩阵、章节树、团队替换、选课与幂等均新增集成测试。
- 合同边界：R04 资源上传/下载/预览与公告仍属 M2，本版未新增路径、表或迁移；课程 M1 接口完成不代表 M2 范围完成。
- 回归校验：后端全量 **45 个测试通过**（新增 `CourseFlowIntegrationTest` 7 个）；前端 `type-check`、`build` 通过；Redocly CLI `2.94.0 lint --extends=minimal` 无 warning/error；运行时 SpringDoc 的已实现集合与契约一致。

## 1.3.3 实现同步 — 2026-12-26（契约版本仍为 v1.1.0）

- 将本次 1.3.3 在线测验与成绩模块的 17 个操作由 `pending-m1` 更新为 `implemented`：题库与组卷 7 个、在线测验与答卷 5 个、教师批改与成绩发布 4 个、学员成绩查询 1 个；所属标签同步改为“M1 已实现”。
- 契约的操作路径、请求/响应 schema、必填/可空与示例均未变更，`info.version` 保持 `1.1.0`；只同步实现状态与说明文字。
- 累计状态：31 个操作中 **21 个已实现**（认证与账户 4 个 + 本次 17 个），**10 个待实现**（课程与选课 4 个、教师课程内容 6 个，继续保留 `pending-m1`）。
- 实现备注：`CourseAccessService` 作为 B-05 的初始实现落地，按 `ADMIN` / 教学团队教师 / 已选且课程已发布学生判定只读访问；为满足 `GET /grades/me` 展示课程名，额外提供 `courseTitle(Long)`，属于对 B-05 提案的补充，待课程模块负责人确认。
- 回归校验：后端完整 Maven 测试 38 个通过（含 `ExamGradeFlowIntegrationTest` 5 个）；前端 `type-check` 与 `build` 通过；Redocly CLI `2.94.0 lint --extends=minimal` 无 warning/error。

## v1.1.0 — 2026-12-26（M1 开工前修订稿，待组会追认）

- 依据更新为需求确认记录 v1.1 修订稿、项目启动会纪要暨技术路线决议 v1.3 修订稿；已发布基线仍为 v1.0/v1.2。
- 新增并已实现 `POST /api/v1/auth/register`（公开学员自助注册）：固定授予 `STUDENT` 角色、不自动登录、不返回 token；成功 201 返回 `UserInfoApiResponse`，用户名重复 409 / 40901，参数错误 400 / 40001。
- 契约操作共 31 个：4 个已实现（注册、登录、当前用户、管理员权限探针）、27 个 M1 待实现（带 `x-implementation-status: pending-m1`）。
- 明确 M1 执行口径：`ADMIN` 可管理全部课程；成绩只做在线小测核定/发布/查询/核对，不做成绩导入、汇总统计、导出、期末/加权/预警；新增自助注册纳入 M1 现场验收。
- 权限提案（B-05，待评审）：未登录 401；角色入口不符或可见资源细粒度权限不足 403；资源不存在或按数据范围不可见 404；不改变 27 个待实现操作的 `pending-m1` 状态。
- 回归校验：全量后端 33 个测试通过、前端 `type-check`/`build` 通过；Redocly CLI `2.94.0 lint --extends=minimal` 通过（无 warning/error）。

## v1.0.0 — 2026-12-17（D3 初始基线）

- 首次发布 `openapi-v1.yaml`（OpenAPI 3.0.3），依据技术路线决议 v1.2 与需求确认记录 v1.0。
- D3 已实现并注册：`POST /api/v1/auth/login`、`GET /api/v1/auth/me`、管理员方法级权限探针 `GET /api/v1/auth/admin/access-check`。
- 定义 M1 待实现契约 27 个操作：课程与选课 4、教师课程内容 6、题库与组卷 7、在线测验与答卷 5、教师批改与成绩发布 4、学员成绩查询 1；全部带 `x-implementation-status: pending-m1`。
- 固化统一响应/分页/时间/分数约定、错误码、JWT Bearer 鉴权、RBAC 角色扩展、评分与成绩发布状态机、导入逐行校验结果、比例组卷与快照、简答题人工批改留痕。
- 明确排除：期末成绩、加权总评、预警、资源上传/转换/预览、退选课、成绩邮件通知。
- 基本校验：Redocly CLI `2.94.0 lint --extends=minimal` 通过，无 warning/error；运行时 SpringDoc/Actuator/Swagger 可访问性由后端测试验证。

## 变更模板（后续使用）

| 日期 | 变更人 | 契约版本 | 变更接口/字段 | 影响模块 | 兼容性说明 |
|:---|:---|:---|:---|:---|:---|
| 2026-12-17 | SPM-8 技术负责人 | v1.0.0 | 初始 M1 P0 契约 | 全部 | 初始版本；待实现接口尚未上线 |
| 2026-12-26 | SPM-8 工程约定清理 | v1.1.0（修订稿，待追认） | 新增 `POST /api/v1/auth/register`；权限口径与 R11 边界说明；OpenAPI `info.version` 升到 1.1.0 | 认证/用户、前端角色路由与菜单、课程/测验成绩文档 | 兼容新增（不删除/不改既有 v1.0.0 操作）；注册已运行，其余 27 操作仍为待实现契约 |
| 2026-12-26 | 朱家琦（1.3.3 测试与成绩） | v1.1.0（实现状态同步） | 17 个题库/组卷/测验/答卷/批改/发布/成绩查询操作改为 `implemented` | 后端 exam、grade、course 访问判定；前端学员测验与成绩、教师测验与批改页面 | 无契约结构变更；课程与选课、教师课程内容共 10 个操作仍待实现 |
| 2026-12-27 | 黄琦铮（1.3.2 课程与选课） | v1.1.0（实现状态同步） | 10 个课程/章节/团队/选课操作改为 `implemented`，标签同步为“M1 已实现” | 后端 course、user 只读账号摘要；前端教师课程/题库页面；测试与文档 | 无契约结构变更；M1 契约 31/31 全部已实现，R04/M2 不包含在本版 |
| 2026-12-27 | 黄琦铮（1.3.2 M2 资源与公告） | v1.2.0 | 新增资源/分片/公告 18 个操作及 `Resource*`、`Announcement*` Schema/参数 | 后端 resource、course 公告；V4 迁移；前端教师资源/公告页面；文档与测试 | 兼容新增；不修改 M1 路径，M2 其他分工仍不包含 |
| 2026-12-31 | 陈宏宇（1.3.2 留言板 1.1.6） | v1.3.0 | 新增留言列表/发表/删除 3 个操作及 `Message*` Schema、`MessageIdPath`、留言板标签 | 后端 course 留言模块；V5 迁移；学员留言板页面；契约、文档与测试 | 兼容新增；不修改 M1 与 M2 资源/公告路径；不含多级回复/审批/敏感词/点赞/附件/独立教师管理页 |
