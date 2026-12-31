# SPM-8 组内工程约定

> **状态：组内执行约定（2026-12-26 修订稿，待组会追认；2026-12-31 实现同步：M2 资源/公告、留言板、在线预览及三角色前端业务页面均已落地，契约 v1.4.0/55 操作）。** 本文件把《SPM-8 M1 开工前待确认约定清单》第四部分 D 类约定落为可执行规则，并记录本次配套改动；它不替代教师签字的需求确认，也不改变已确认的 R04、R05、R10、R11 范围。

## 1. 适用范围与分工

- 适用仓库：`D:\_projects\项目管理作业` 的 `backend/`、`frontend/`、`docs/`、`deploy/`；课程过程材料在 `deliverables/`，历史归档不改写。
- 需求事实来源：[启动会纪要 v1.3（修订稿）](../../deliverables/SPM-8/kickoff/SPM-8%20项目启动会纪要暨技术路线决议.md) → [需求确认记录 v1.1（修订稿）](../../deliverables/SPM-8/requirements/SPM-8%20需求确认记录.md) → [OpenAPI v1](../api/openapi-v1.yaml) 是接口唯一事实来源。
- 角色基线（2026-12-26 对调后）：朱文清（项目经理／产品与文档）、黄琦铮（教师端负责人／全栈）、王浩天（公共底座／账户与权限）、朱家琦（测试与部署／测试与成绩）。

### 1.1 公共文件与模块边界

| 归属 | 维护人 | 文件/包 | 协作方式 |
|:---|:---|:---|:---|
| 公共底座 | 王浩天 | `backend/src/main/java/com/spm/SpmApplication.java`、`config/`、`common/`、`application*.yml`、`db/migration/`、根 `pom.xml` | 其他成员提 PR/issue，不并行直接改公共文件 |
| 用户与权限 1.3.1 | 王浩天 | `auth/`、`user/`、`sys_user*` 表 | 注册已落地，其余用户管理按 M1 任务排期 |
| 课程与资源 1.3.2 | 黄琦铮 | `course/`、`resource/`、`course*` 表 | 对外提供 `CourseAccessService` 与课程/章节/团队/选课 M1 接口、资源/分片上传/公告 M2 接口（见下文与[资源公告设计](resource-announcement-design.md)） |
| 测试与成绩 1.3.3 | 朱家琦 | `exam/`、`grade/`、`question*`、`paper*`、`exam*`、`attempt*`、`grade*` 表 | 只调用课程模块 Service 判断归属 |
| 文件转换与预览 1.3.4 | 王浩天 | `preview/`（M2，已实现） | 已进入 OpenAPI v1.4.0 的 3 个 M2 操作；不新增数据库表/迁移，缓存与转换临时目录位于磁盘 |
| 前端外壳与角色路由 | 建议王浩天（组会指定） | `frontend/src/layouts/WorkbenchLayout.vue`、`frontend/src/router/index.ts`、`frontend/src/router/modules/types.ts`、`frontend/src/router/modules/index.ts`、`frontend/src/config/menu.ts` | 各角色/业务域只改自己的模块文件，不改外壳 |

## 2. 表归属与迁移规则

- **表归属（只写自己的表）**：1.3.1：`sys_user`、`sys_role`、`sys_user_role`；1.3.2：`course`、`course_chapter`、`course_teaching_team`、`course_enrollment`、`resource`、`resource_upload_session`、`resource_upload_part`、`announcement`；1.3.3：`question_import_batch`、`question_import_error`、`question`、`question_option`、`paper`、`paper_ratio_rule`、`paper_question`、`exam`、`exam_attempt`、`attempt_answer`、`grade`、`grading_audit_log`。**模块只写自己的表，跨模块只读走 Service 接口，不直接写对方表、不跨模块 JOIN 后回写。**
- **迁移已执行不可改**：`backend/src/main/resources/db/migration/V1__init.sql`（19 张 M1 业务表与角色字典）、`backend/src/main/resources/db/dev/V2__dev_seed.sql`（dev/test 演示账号）、`backend/src/main/resources/db/dev/V3__exam_demo_seed.sql`（dev/test 演示课程/题库/试卷/测验）、`backend/src/main/resources/db/migration/V4__resources_and_announcements.sql`（M2 资源/分片/公告 4 表）与 `backend/src/main/resources/db/migration/V5__course_messages.sql`（M2 留言板 1 表）已执行，不得修改。
- **新迁移从 V6 起**：V4 已由 1.3.2 M2 资源/公告使用，V5 已由 1.3.2 留言板（1.1.6）使用；1.3.4 在线预览（王浩天）不新增表、不占用迁移号（任务状态在 JVM 内存，缓存/临时文件在磁盘）；后续版本仍由王浩天统一分配（`V6__<desc>.sql`、`V7__...`），同一 PR 只用未分配的号；不得两个人同时认领同一版本。数据库仍为 H2 2.x 文件/内存模式，不引入 MySQL/Redis/消息队列。
- **测试锁死解除**：`DatabaseConstraintIntegrationTest` 改为包含基线表并断言不出现期末/预警/加权表；`ProductionMigrationIsolationTest` 改为断言生产位置只迁移共享脚本、保留基线表且 `sys_user=0`、角色字典为 3；`InfrastructureIntegrationTest` 改为运行时 OpenAPI 已实现路径与契约 `x-implementation-status: implemented` 对齐，并用 `@Hidden` 排除测试支持接口。以后新增接口/迁移无需改这三处旧断言。

## 3. 错误码、响应与审计

- 统一响应 `ApiResponse{code,message,data}`；通用错误码 `40001` 参数校验、`40002` 坏 JSON、`40101` 未认证/令牌无效、`40301` 无权限、`40401` 资源不存在、`40501` 方法不支持、`40901` 冲突、`41501` 媒体类型不支持、`42201` 业务规则不满足、`50001` 内部错误。1.3.4 在线预览新增 `40902` 预览未就绪、`40903` 预览失败、`42202` 不支持的类型、`42203` 预览源无效、`42204` 预览源超限、`50301` 队列满、`50302` 转换器不可用；HTTP 状态与业务码同时正确，预览失败仅返回稳定失败码与安全提示，不回显路径/命令/stderr。
- **优先复用通用码**；新增业务码须先改 `ErrorCode`、OpenAPI 错误码表和测试，再在代码中使用。模块号段（建议）：1.3.1 `41xxx`，1.3.2 `42xxx`，1.3.3 `43xxx`，公共 `40xxx`；`40901` 已用于注册用户名重复。HTTP 状态与业务码同时正确，错误响应不回显堆栈、SQL、表结构。
- **审计与操作人**：`created_by`/`updated_by` 由后端从 `UserPrincipal.id()` 取当前登录用户，绝不信前端传入的 `userId`/`operatorId`。注册自助账户时操作人与新用户相同（`created_by = updated_by = 新用户 id`），由服务端事务内回填。简答题改分、成绩发布等审计表必须记录操作人、时间、修改前后值/原因（字段随对应迁移确定）。

## 4. 本地数据库隔离与测试数据

- 每人本地用 `SPM_DB_PATH` 指定自己的 H2 文件（相对仓库根解析），**不能多人共用 `data/spm.mv.db`**；同一文件只能被一个后端进程打开。
- 自动化测试固定用独立内存库 `jdbc:h2:mem:spm_test`（`application-test.yml`），不写开发库。
- **样例数据**：现有 dev/test 种子含 3 个演示账号（V2）与 1 门演示课程、题库、试卷、在线测验（V3）；V4 只建资源/公告结构，不含演示资源/公告；V5 只建留言表。后续演示用样例以“新增 dev 迁移（V6+，仅 `db/dev`）或测试夹具”为准，不改 V2/V3/V4/V5；前端只展示真实接口数据，不用假数据；联调 mock 统一从 OpenAPI 契约生成（如 Prism/mock server），不各写一份。

## 5. 前端模块化约定

- **路由文件位置**：`frontend/src/router/modules/<role>.ts`（`public.ts`、`student.ts`、`teacher.ts`、`admin.ts`），各自导出 `RoleRouteModule { id, owner, role, routes, menu }`；`index.ts` 只负责汇总，`router/index.ts` 只创建 router 与守卫。新增业务域时在对应角色模块增加路由与菜单项，必要时拆出 `<role>/<domain>.ts` 并在角色模块汇总，不改 `router/index.ts`。
- **路由命名与权限**：`name` 用 kebab-case（如 `student-courses`、`teacher-question-bank`）；受保护路由必须带 `meta: { requiresAuth: true, roles: ['STUDENT'|'TEACHER'|'ADMIN'], title: '...' }`；`meta.roles` 是前端显示/导航限制，不是后端授权替代。后端仍以 URL 权限 + 方法级 `@PreAuthorize` + 资源归属校验为准。
- **菜单挂载**：菜单随角色模块导出，`config/menu.ts` 只按 `order` 返回；`WorkbenchLayout.vue` 不维护业务菜单。`status: 'available'` 的菜单才渲染 `router-link`，`pending-m1` 只展示“待实现”且不可点击、不注册路由、不渲染假页面；当前三角色规划的业务菜单均已 `available` 并接入真实页面。新增菜单必须同步 `available`/`routeName` 与实际路由，否则视为未完成。
- **接口层**：每个业务域一个 `frontend/src/api/<domain>.ts` 和 `frontend/src/types/<domain>.ts`，统一走 `request<T>`、`ApiError`、`getErrorMessage`；不硬编码后端地址/密钥；页面复用 Element Plus 与 `ErrorState`，合并后不展示假数据。
- 前端注册页已接入公开路由 `/register`，调用真实后端自助注册（`POST /api/v1/auth/register`）；注册成功不自动登录，跳回登录页并按后端规范化用户名预填。

## 6. 跨模块接口

1.3.3 业务服务不直接查 `course`/`course_teaching_team`/`course_enrollment`。课程模块对外提供只读 `CourseAccessService`（接口与最终实现位于 `com.spm.course.service`），供 1.3.3 的题库、组卷、测验、批改、成绩发布前校验；1.3.3 增补的 `courseTitle(Long)` 只读方法用于成绩列表展示课程名，课程模块已确认并保留。语义与错误口径见 [跨模块接口说明与提案留档](cross-module-course-access.md)；2026-12-27 课程模块补齐完整访问矩阵测试，1.3.3 既有调用与测试保持通过。

课程模块需要校验教学团队成员/展示姓名时，反向调用用户模块 `UserAccountService.findAccountsByIds` 获取 `UserAccountLookup` 只读摘要（不含密码哈希）；课程模块不直读 `sys_user*` 表。这是对“跨模块只读走 Service”的一次对向落地，1.3.1 如提供更完整用户目录接口可保持该抽象不变。

## 7. 事务、幂等与并发

- 单模块写操作在一个 `@Transactional` 事务内完成；跨模块校验只读、不做分布式事务。不要用“先查再写”单独保证唯一性，必须配合数据库唯一约束。
- 在线预览的转换任务不在数据库事务内：使用有界线程池异步执行、同资源单飞去重，状态 `QUEUED → CONVERTING → READY/FAILED`，外部 LibreOffice 转换超时/取消需清理进程树；输出 PDF 通过结构与大小/页数校验后才能原子发布到缓存，缓存键含资源 ID、内容 SHA、转换器版本与格式版本。
- **注册**：用户名统一 `trim().toLowerCase(Locale.ROOT)`，先查重给友好 409，再由唯一约束兜底并发；`sys_user` 与 `sys_user_role` 同一事务插入，BCrypt 哈希入库，响应不回传密码/哈希/令牌。并发插入异常按冲突返回，不暴露 SQL。
- 提交答卷：`UNIQUE(exam_id, student_id)` + 服务端事务 + 幂等返回（重复提交返回已提交结果/明确冲突，不重复计分）；成绩发布、简答批改同理，审计日志与状态变更同事务。

## 8. 测试最低要求与本地验证

- 每个新增接口至少覆盖：正常路径、未登录 401、无权限 403、资源归属越权、关键业务规则（简答题不自动给分、成绩未发布学员不可见、重复提交幂等）；MockMvc 测试使用 `@ActiveProfiles("test")` + `@Transactional` 或唯一用户名，避免相互污染。
- **本地命令**（PowerShell，`$env:JAVA_HOME` 指向 JDK 17）：
  - 后端：`cd backend; .\mvnw.cmd test`
  - OpenAPI：`npx --yes @redocly/cli@2.94.0 lint --extends=minimal docs/api/openapi-v1.yaml`
  - 前端：`cd frontend; npm run type-check; npm run build`
  - 迁移：只改 `V6+`，禁止编辑 V1/V2/V3/V4/V5。
- DoD：代码合并、编译/测试/类型检查通过、契约/迁移/README 同步、至少 1 人评审、实际人时已记录。当前后端全量测试 **89 个**（默认执行 86 个通过、3 个可选的 LibreOffice 真实转换用例跳过；显式开启后 3/3 通过），含新增 1.3.4 预览 6+3+9+8 个自动化用例与 3 个真实转换用例；1.3.2 M2 资源 6、公告 3、留言板 5、课程 7 与 1.3.3 的 5 个集成用例保持通过。详见[课程系统测试记录](../acceptance/M1-course-system-test.md)、[资源公告系统测试记录](../acceptance/M2-resource-announcement-system-test.md)、[成绩系统测试记录](../acceptance/M1-exam-grade-system-test.md)与[在线预览系统测试记录](../acceptance/M2-online-preview-system-test.md)。

## 9. 分支、接口变更与合并

- 分支 `feat/<WBS>-<desc>`（例如 `feat/1.3.3-online-exam-grades`）；提交信息带 WBS/编号。
- 契约先行：新增/变更接口先更新 `docs/api/openapi-v1.yaml`、`CHANGELOG.md`、`docs/api/README.md`，再改代码与测试；至少提前 1 天在组会/群公告，本 PR 将注册契约与实现一并公告评审。已发布契约路径/字段如需删除或改语义，应升 v2 或评审同意后替换；本次仅新增兼容操作与澄清描述。
- `main` 始终可构建；至少 1 人评审后合并；不提交 `.env`、H2 数据文件、构建产物、个人临时脚本。

## 10. 文档版本约定

- 需求/启动会/API/README 的每次实质修订须改版本号并在“版本记录/修订说明/CHANGELOG”写明日期、修订人、变更与影响；历史归档（第一、二周周报 docx/pdf、教师 12-17 原确认意见）不改。OpenAPI 当前为 v1.4.0（2026-12-31 新增 1.3.4 在线预览 3 操作，累计 55 个 implemented 操作）。
- 本次将启动会升为 v1.3（修订稿）、需求确认记录升为 v1.1（修订稿），补 2026-12-26 分工对调、R11 范围核减、注册与管理员范围口径。**是否正式追认为组会决议由组会确认，追认前相关基线以 `main` 已有 v1.2/v1.0 为已发布、本分支为待评审修订。**

## 11. 仍未关闭（需教师/组会）

- C-01～C-05 / Q-01～Q-05 产品口径（预览旧格式与上限、题型/补考/时长、组卷比例、导入模板/评分精度、小测成绩是否需统计导出/外部导入）：由朱文清与教师确认后回填需求确认记录；未确认前按现有契约默认值/已确认边界实现，不擅自加功能。
- B-04 共享外壳维护人：本 PR 暂按建议王浩天登记，待组会确认。
- B-05 `CourseAccessService` 接口：课程模块已在 2026-12-27 补齐最终实现、`courseTitle` 只读增补与访问矩阵回归；剩余仅在组会/互评中由朱家琦确认接口调用结果，技术实现不再阻塞。
- B-01 密码/展示名规则：本 PR 写入契约并实现（8-64 可见 ASCII、至少字母+数字、无空白；展示名去空白后 1-100 字符），需产品/教师追认。
- 管理员全课程范围（B-07）已在契约写为规则，属于组内口径，仍需组会追认；如需“被授权管理员”另立授权模型。
