# M1 课程与选课系统测试记录（黄琦铮部分）

> 记录日期：2026-12-27（Asia/Shanghai）  
> 工作分支：`feat/1.3.2-course-enrollment`（从 PR #7 `feat/1.3.3-online-exam-grades` 的 `c531003` 新建的本地分支，未改 `main`）  
> 记录性质：开发自测与接口联调记录，**不是教师验收签字，也不是组会追认**。本次按已确认的范围只完成黄琦铮的 M1 剩余部分；M2 的资源上传/公告/预览不冒充完成。

## 一、范围与结论

本次按分工与 OpenAPI v1 完成 1.3.2 的 M1 剩余交付，并在真实接口上补齐教师端的课程、题库与组卷页面：

- **1.3.2 课程与资源服务（M1 部分）**：课程浏览/详情、教师创建/编辑课程、章节树增改删、教学团队全量更新、学员选课与我的选课，共 **10 个后端操作**；同时将 `CourseAccessService` 从 1.3.3 的初始实现评审落地为课程模块最终实现，并补齐权限矩阵测试。
- **教师端前端（黄琦铮负责）**：新增 `/teacher/courses`（基本信息、Markdown 章节树、教学团队）与 `/teacher/questions`（题库维护、`.xlsx` 批量导入、按题量/分值比例组卷及固化快照查看）；菜单从 `pending-m1` 改为 `available`，不展示假数据。教师端登录/角色路由沿用已有实现；1.3.3 已提供的测验、批改与成绩页面保持可用。
- **协作依赖**：题库/组卷/测验/成绩的后端 17 个接口与测验/成绩页面来自 PR #7；本分支**直接基于该未合并分支**以避免重复实现，后续需 PR #7 与本分支一并评审合并。本分支不改变 1.3.3 的业务规则。
- **不做**：资源上传/下载/预览、资源与公告管理、公告栏、留言板、文件转换属于 R04/M2，OpenAPI 尚无对应接口，本分支不新增假接口、假表或假页面；学员端课程浏览/选课页面、管理员页面与前端注册页仍未实现。

本地自动化与浏览器冒烟结论：**后端 45/45 测试通过；前端 type-check/build 通过；OpenAPI 31/31 均 `implemented`；真实 Chromium 冒烟完成教师登录、课程创建、章节新增、题库切换、`.xlsx` 导入、简答题新增与比例组卷并看到复算/快照**。未做 Docker 实跑、JDK 17 实机复测与完整全角色浏览器 E2E。

## 二、WBS 对照

| WBS | 工作包 | 本次交付 | 状态 |
|:---|:---|:---|:---|
| 1.2.1 | 登录与权限 | 复用已有登录、JWT、角色路由守卫；教师菜单/页面按角色开放，越权入口不注册；本次无新增登录接口 | 已满足 M1 入口 |
| 1.2.2 | 课程内容编辑 | `/teacher/courses`：创建课程草稿、编辑课程基本信息与发布状态、Markdown 章节树增减改、发布章节与负责人级权限 | 本轮完成 |
| 1.2.3 | 资源与公告管理 | 不在 M1；无契约、无 V4 迁移、无资源/公告页面 | M2 待做，未冒充 |
| 1.2.4.1 | 题库维护与组卷 | 复用 PR #7 的题库/导入/组卷后端；本轮新增 `/teacher/questions` 全部交互，含逐行导入错误与比例复算/快照显示 | 本轮完成教师端 |
| 1.2.4.2 | 批改与手动打分 | 复用 PR #7 的教师答卷/简答批改页面与评分接口，本次回归保持通过 | 已有实现保持 |
| 1.3.2 | 课程与资源服务 | 课程/章节/团队/选课 10 个接口与课程访问矩阵完成；资源 M2 | M1 完成、资源待 M2 |

## 三、接口与权限验收核对

### 3.1 10 个新接口

| 接口 | 主要验收点 | 自动化覆盖 |
|:---|:---|:---|
| `GET /api/v1/courses` | 分页、关键字、角色裁剪；ADMIN 全部、TEACHER 仅团队、STUDENT 仅已发布；非法分页/关键字 400 | `CourseFlowIntegrationTest` 1、2、6 |
| `POST /api/v1/courses` | TEACHER/ADMIN 创建 `DRAFT`；编码/标题校验；编码忽略大小写重复 409；TEACHER 自动登记 `LEAD_TEACHER` | 1、2、6 |
| `GET /api/v1/courses/{courseId}` | 团队/学员/管理员可见范围；404 不泄漏；学员只返回 `PUBLISHED` 章节；章节按树形、sortOrder、id 深度优先 | 1、3、5 |
| `PUT /api/v1/courses/{courseId}` | 全量更新标题/摘要/描述/状态；仅负责人或 ADMIN；普通团队成员 403、外团队 404；非法状态/空标题 400 | 1、2、4、6 |
| `POST /api/v1/courses/{courseId}/chapters` | 顶层/子章节、同课程父章节校验、跨课程父章节 404、越权写 403/404 | 3、4、6 |
| `PUT /api/v1/courses/{courseId}/chapters/{chapterId}` | 全量更新、跨课程 404、自指/后代成环 422 | 3 |
| `DELETE /api/v1/courses/{courseId}/chapters/{chapterId}` | 连同后代子树删除；子树含已发布章节 409；不存在/不属于课程 404 | 3 |
| `PUT /api/v1/courses/{courseId}/teaching-team` | 全量替换；仅启用 TEACHER 账号；至少一名负责人；重复 userId/空成员 400、无负责人/非教师 422；负责人转移即时生效；ADMIN 可操作 | 4、6 |
| `POST /api/v1/enrollments` | 仅 STUDENT；只从登录态取 studentId；仅 `PUBLISHED` 可见；重复选课 409；未登录 401、其他角色 403 | 5 |
| `GET /api/v1/enrollments/me` | 仅本人有效选课；按选课时间倒序分页；不接受其他学员身份；教师/管理员角色入口 403 | 5 |

### 3.2 关键权限与业务口径

- **B-05 最终实现**：`ADMIN` 全课程 `canManageCourse/canTeach/canView`；`LEAD_TEACHER` 全部管理；普通 `TEACHER` 与 `ASSISTANT` 可教学但不能改课程元数据/章节/团队；已选且课程 `PUBLISHED` 的 `STUDENT` `canView/canAttempt=true`；课程不存在全 false。`CourseFlowIntegrationTest` 第 7 个用例覆盖 7 类主体、课程状态/团队角色/选课变化后的实时重算及未知课程；1.3.3 既有 5 个用例全通过。
- **状态与错误码**：未登录 40101；角色入口不符 40301；资源按数据范围不可见 40401；请求字段/枚举/分页错误 40001；唯一性/状态冲突 40901；章节成环、团队账号/负责人规则、比例无解 42201。全员仍复用 `ErrorCode`，未新增业务码。
- **冲突与并发**：课程编码预检后由 `uk_course_code` 唯一约束兜底；选课预检后由 `uk_enrollment_course_student` 兜底；章节、课程、团队写入均 `@Transactional`，审计字段取 `UserPrincipal.id()`，不信前端 `userId/operatorId`。
- **跨模块边界**：课程表仅 `course` 包读写；教学团队账号校验与姓名展示经用户模块新增的只读 `UserAccountService.findAccountsByIds` 返回 `UserAccountLookup`（无密码哈希），不直读 `sys_user*`；1.3.3 仍经 `CourseAccessService`，不直查课程表。保留并确认 `CourseTitle(Long)` 只读方法。
- **章节删除口径**：契约“状态不允许返回 409”落地为**子树中任一章节为 `PUBLISHED` 即 409**；先改为草稿后删除。删除按叶子到根在同一事务完成，并兼容 `ON DELETE CASCADE`。课程没有删除接口（OpenAPI 未定义）。
- **课程状态口径**：契约只列 `DRAFT/PUBLISHED/ARCHIVED` 枚举，未定义迁移状态机；本实现允许 `PUT` 在这三个合法值间变更，并按当前值立即重算可见性/作答能力。若组会后续给出迁移限制，需补测试再收紧。
- **管理员建课**：ADMIN 创建课程为 `DRAFT`，不伪造 TEACHER 教学成员；ADMIN 可立即查看、编辑、加章节，并可通过团队接口加入真实 TEACHER。纯 TEACHER 创建时自动成为 `LEAD_TEACHER`。

## 四、实际验证记录

### 4.1 后端全量测试

环境：macOS arm64；本机未安装独立 JDK 17，使用 IntelliJ IDEA 内置 JBR `21.0.8` 作为 Maven 运行时，项目 `maven.compiler.release=17`；使用已有 Maven `3.9.6` 与工作区隔离的本地仓库（未改项目依赖）。

```bash
cd backend
JAVA_HOME='<IntelliJ JBR 21>' \
  '<maven-3.9.6>/bin/mvn' -q -Dmaven.repo.local='<workspace>/.cache/m2/repository' test
```

结果（`target/surefire-reports/TEST-*.xml` 汇总）：**Tests run 45, Failures 0, Errors 0, Skipped 0**。

| 测试类 | 用例数 | 覆盖重点 |
|:---|---:|:---|
| `AuthFlowIntegrationTest` | 19 | 原有登录、JWT、401/403、响应/异常约定 |
| `RegistrationIntegrationTest` | 6 | 学员注册、防提权、重复/边界 |
| `CourseFlowIntegrationTest`（本轮新增） | 7 | 课程/章节/团队/选课与 CourseAccessService 矩阵 |
| `ExamGradeFlowIntegrationTest` | 5 | 1.3.3 闭环回归、权限隔离、试卷快照/改分留痕 |
| `InfrastructureIntegrationTest` | 5 | 内存 H2、Flyway、健康检查、**运行时 SpringDoc 与契约 31 个 implemented 完全一致**、Swagger UI |
| `DatabaseConstraintIntegrationTest` | 2 | 19 张表与约束、无越界成绩表 |
| `ProductionMigrationIsolationTest` | 1 | prod 只执行共享迁移、无演示账号 |
| **合计** | **45** | 0 failure / 0 error / 0 skipped |

> 测试日志中的 `IllegalStateException: SQL syntax error: SELECT password_hash FROM sys_user` 是旧用例故意触发的 500 不泄漏断言，不是失败。

### 4.2 前端检查与构建

环境：Node `v24.15.0`、npm `11.12.1`，依赖按 `package-lock.json` 重新 `npm ci` 安装（缓存写到工作区 `.cache`，不入库）。

```bash
cd frontend
npm run type-check   # vue-tsc --noEmit，退出码 0
npm run build        # 1526 modules transformed，退出码 0，dist/ 忽略入库
```

### 4.3 OpenAPI 校验与实现状态

```bash
npm exec --yes --cache ../.cache/npm --package=@redocly/cli@2.94.0 -- \
  redocly lint docs/api/openapi-v1.yaml --extends=minimal
```

结果：`Your API description is valid.`，无 warning/error；契约 31 个操作全部 `x-implementation-status: implemented`，无 `pending-m1`；`info.version` 仍为 `1.1.0`（仅实现状态/说明同步，路径、字段、请求响应 schema 未改）。运行时路径集合一致性由 `InfrastructureIntegrationTest` 断言。

### 4.4 真实浏览器冒烟（Chromium Headless）

以独立 H2 文件库（仓库 `.tmp/`、不写入 `data/`）、隔离端口 `18080` 启动打包后的后端，Vite 开发服务器 `5173` 通过 `SPM_DEV_PROXY_TARGET=http://localhost:18080` 代理；`teacher01 / Teacher@123` 在真实 Chrome Headless 中登录后验证：

1. 教师工作台显示教师端能力 `3 / 3 已开放`。
2. `/teacher/courses` 加载种子 `SPM-DEMO`（“软件项目管理（演示课程）”）。
3. 通过“新建课程”对话框创建 `UI-SMOKE-*` 草稿，详情显示成功，`teachingTeam[0]` 为当前教师。
4. 通过“新增顶层章节”对话框保存 Markdown 章节，树形列表刷新后出现该章节。
5. 进入 `/teacher/questions`，切换到 `SPM-DEMO` 后列表出现 V3 的 3 道题。
6. 在“比例组卷”设置 66.67% / 33.33% 的题量、分值比例并提交，出现试卷 #2：比例复算 4 行均“满足”，并显示 3 道固化快照（题目/选项/分值）。
7. 通过“批量导入”选择含简答题与单选题各 1 行的 `.xlsx` 文件，页面显示批次 #2“全部成功 / 总行数 2 / 成功 2 / 失败 0”，列表出现导入题目。
8. 通过“新增题目”对话框切换到简答题，填写题干与参考答案并保存；对话框关闭后题库列表刷新出现新题。
9. 全程无未处理的 `pageerror` 或浏览器 console error；在独立请求中复核返回 `ratioRules[*].satisfied=true`。

该冒烟不替代完整 UI 测试：没有点击校验题目编辑/归档、团队编辑弹窗、章节成环/删除冲突等全部错误分支；这些路径由后端集成测试/静态类型检查覆盖，仍未做各角色、各视口的完整浏览器 E2E（见第六节）。

### 4.5 仓库与迁移检查

- 未修改 `V1__init.sql`、`V2__dev_seed.sql`、`V3__exam_demo_seed.sql`；课程/章节/团队/选课表已在 V1，**无需新增 V4 迁移**。M2 资源表仍无契约，不提前建表。
- 未改 `main`；不提交 `.env`、H2 文件、`node_modules`、`dist`、`.cache`、个人临时脚本与浏览器冒烟脚本。实际工时未在本次伪造，仍由本人在共享工时台账按 WBS 记实。

## 五、交付文件索引

- 后端：`backend/src/main/java/com/spm/course/{controller,dto,service}/`（`CourseController`、`EnrollmentController`、`CourseDtos`、`CourseService`、`TeachingTeamService`、`EnrollmentService`、`CourseJdbcSupport`、最终 `CourseAccessServiceImpl`）；`user/service/UserAccountLookup.java` 与 `UserAccountService.findAccountsByIds`。
- 测试：`backend/src/test/java/com/spm/course/CourseFlowIntegrationTest.java`。
- 前端：`frontend/src/api/{course,question}.ts`、`frontend/src/types/{course,question}.ts`、`frontend/src/views/teacher/{TeacherCourseView,TeacherQuestionBankView}.vue`、`router/modules/teacher.ts`、`components/exam/ExamShell.vue`、`config/workbench.ts`、工作台/登录/403 文案。
- 契约与文档：`docs/api/openapi-v1.yaml`、`docs/api/README.md`、`docs/api/CHANGELOG.md`、`docs/engineering/{README,cross-module-course-access}.md`、根/后端/前端 README、`docs/README.md` 与本记录。

## 六、未完成边界、残余风险与待确认

1. **未合并依赖**：本分支基于 PR #7 未合并提交 `c531003`；最终合并前需评审 PR #7 与本分支，若远程继续推进，应 rebase 并只保留本分支 1.3.2/教师页面增量。
2. **M2 不在此次范围**：资源区/资源上传下载分片断点续传、资源与公告管理、在线预览、留言公告仍待做；不能据本次 31 个 M1 操作宣称 26 个工作包全部完成。Q-01～Q-05 仍未获教师回填，本次未替其定值。
3. **前端未交付范围**：学员端课程浏览/选课页面（朱文清主责）、管理员前端页面、前端注册页未实现；管理员操作目前仅后端 API 可用。教师端资源/公告页面亦未实现。
4. **未实机复测环境**：无独立 JDK 17 运行时实际复测（用 JBR 21 编译/运行，release 17）；Docker/Nginx/HTTPS 与备份恢复未在本次复测。
5. **浏览器覆盖有限**：真实 Chromium 冒烟覆盖教师登录、课程创建、章节新增、题库切换、`.xlsx` 导入、简答题新增、比例组卷的 happy path；未跑题目编辑/归档、团队对话框、章节删除冲突等交互及全错误分支，前端以 type-check/build 与真实冒烟为准，不表述为完整 E2E 验收。
6. **待组会/互评确认**：B-05 的 `ASSISTANT` 可教学口径、模块归档后学员 `canView=false`、课程状态可取三值但不设迁移限制、ADMIN 建课不自动加教学成员，均已写入接口/工程文档与测试；B-07 管理员全课程口径仍待组会追认，若组会调整需同步修改实现与测试。
7. **实际人时/挣值**：本次为开发与自测产出，未编造实际工时、EV/AC 或教师验收结论；由项目过程负责人按台账补录。
