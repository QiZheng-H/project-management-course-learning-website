# frontend · 前端工程

> **状态：M2 前端业务页面已全部完成并合并到 `main`，全部接入路由/菜单。** 教师端已有 `/teacher/resources`（资源、SHA-256、分片上传/断点续传/秒传、发布/撤回、受保护下载与在线预览）、`/teacher/announcements`（草稿/发布/撤回/置顶/归档/删除）与 `/teacher/messages`（课程留言管理）；学员端已有 `/register`、`/student/courses`（含课程详情 `/student/courses/:courseId`）、`/student/resources`（含在线预览）、`/student/announcements`、`/student/message-board`；管理员端已有 `/admin/courses`、`/admin/questions`、`/admin/exams`、`/admin/grades`。所有页面调用真实后端接口；文件转换/在线预览（1.3.4）已接入学员与教师资源页。

## 当前已实现

- `/login`：用户名/密码表单、参数校验、错误提示、登录后按角色跳转；密码错误时展示后端统一错误消息；提供“注册新账号”入口，并在注册成功跳回时预填后端规范化用户名与成功提示。
- `/register`：学员自助注册（用户名、显示名称、密码与确认密码），前端按后端规则校验后调用真实 `POST /api/v1/auth/register`；成功后不保存令牌、不自动登录，跳回登录页。后端仍负责用户名唯一性、密码强度与角色约束。
- `/student`、`/teacher`、`/admin`：三个角色工作台，共享 `WorkbenchLayout` 外壳，展示真实登录用户名 `username`、展示名称 `displayName`、角色代码与用户编号；列出各自已开放的业务能力入口。
- **学员端在线测验与成绩（2026-12-26 新增）**：
  - `/student/exams`：列出本人已选且已发布课程的 `ACTIVE` 测验；可开始或继续答题，选择题支持单选/多选、简答题填文本；交卷后显示已提交回执，不直接显示分数。
- `/student/grades`：仅展示教师已确认发布的本人小测成绩（课程、测验、客观分、主观分、总分、满分、发布时间）；未发布记录不显示。
- **学员端课程与选课（2026-12-31 新增）**：
  - `/student/courses`：支持“全部课程 / 我的选课”切换与关键词搜索，分页浏览已发布课程；展示摘要、教学团队、学期、学分/学时与已选状态，可从列表或详情页选课。
  - `/student/courses/:courseId`：展示课程介绍、发布状态的章节内容与教学团队；选课成功后更新状态；对已选但已归档的课程通过我的选课记录兜底展示，对不存在/不可见课程给出明确提示。章节为纯文本安全渲染，不使用 `v-html`。
- **学员端课程资源与公告（2026-12-31 新增）**：
  - `/student/resources`：从“我的已选课程”选择课程，仅列出已发布资源，支持关键词搜索、分页切换课程、下载原文件与在线预览；下载经 JWT 与 blob 处理。“预览”打开公共弹窗：`.docx/.pptx` 由后端转 PDF 后按页渲染，`.md` 安全渲染；未就绪自动轮询，失败/超时保留下载降级。
  - `/student/announcements`：从“我的已选课程”选择课程，仅列出已发布公告，置顶优先排序，支持分页与公告详情弹窗；公告正文按纯文本展示。
- **学员端课程留言板 MVP（2026-12-31 新增，已接入路由/菜单）**：
  - `/student/message-board`（`StudentMessageBoardView.vue`）：从“我的已选课程”（`GET /enrollments/me`）下拉选择课程并分页列出主留言及内嵌回复，显示作者显示名与时间；可发表主留言（1–1000 字符）、对主留言进行一层回复、删除自己的留言（管理员亦显示删除按钮；课程负责人的删除权限由后端判定）；带加载态、空态、错误提示与删除确认。无已选课程时提示先选课。作者只由登录令牌决定，页面不提交 `authorId`。
- **教师端课程留言管理（2026-12-31 新增，已接入路由/菜单）**：
  - `/teacher/messages`（`TeacherMessageManagementView.vue`）：从教学团队所属课程中搜索选择课程，分页查看主留言及其回复，可删除有权删除的留言；本页不提供发表/回复入口。删除按钮仅对留言作者本人或课程管理者（负责人/管理员）显示，最终权限由后端 `CourseAccessService` 判定。无课程时有空态说明，加载与删除均有错误提示与确认。
- **管理员端页面（2026-12-31 新增，四个菜单全部开放）**：
  - `/admin/courses`（`AdminCourseView.vue` 复用 `TeacherCourseView mode="admin"`）：全课程范围查看、创建、编辑课程/章节/教学团队；管理员建课不伪造 `LEAD_TEACHER` 教学成员。
  - `/admin/questions`（`AdminQuestionBankView.vue` 复用 `TeacherQuestionBankView mode="admin"`）：全课程题库维护、`.xlsx` 导入、按比例组卷与固化试卷查看。
  - `/admin/exams`（`AdminExamView.vue` 复用 `TeacherExamView mode="admin"`）：全课程测验创建/发布/关闭、答卷查看、简答题批改与成绩发布。
  - `/admin/grades`（`AdminGradeView.vue` 复用 `TeacherGradeView mode="admin"`）：只读查询全课程小测成绩与批阅/发布状态，不显示“确认发布”操作。
- **教师端测验、批改与成绩（2026-12-26 新增）**：
  - `/teacher/exams`：查看所属教学团队课程的测验列表，按课程新建 `DRAFT` 测验（引用已固化试卷）、发布或关闭测验；查看已提交答卷列表，进入批改详情为简答题评分/改分（发布前改分需填原因），并可发布成绩。
  - `/teacher/grade-publish`、`/teacher/grades`：按课程查看测验的答卷状态并确认发布成绩，或查询已发布成绩；两个入口复用 `TeacherGradeView`，按路由区分发布与查询侧重。
- **教师端课程与教学团队（2026-12-27 新增）**：
  - `/teacher/courses`：按角色范围列出课程，按标题/编码查询；新建课程草稿并自动登记当前教师为负责人；在标签页中编辑课程标题、摘要、Markdown 介绍、发布状态；以树形维护章节（新增顶层/子章节、编辑、删除子树，已发布章节需先改草稿）；全量编辑教学团队（负责人/授课教师/助教，至少一名负责人）。
- **教师端题库与组卷（2026-12-27 新增）**：
  - `/teacher/questions`：选择已管理课程，按题型/题干查询题库；新增/编辑选择题（单选/多选，2–8 个选项与正确项）和简答题（参考答案供人工批改）；归档题目；上传 `.xlsx` 展示成功/失败计数与逐行错误；按题量与分值比例组卷并显示 `ratioRules` 实际复算、题目/选项/参考要点快照，可按试卷编号回看。
- **教师端资源管理（2026-12-27 M2 新增）**：
- `/teacher/resources`：按课程加载资源策略（白名单/上限/分片大小）与资源分页列表；上传对话框在浏览器用 Web Crypto 计算 SHA-256，调用初始化接口只补缺失分片，支持断网/刷新后重新选择同一文件继续上传（服务端返回 `uploadedParts`/`uploadedBytes`），相同内容秒传；列表支持关键字、状态筛选、编辑标题/描述/状态、发布/撤回、删除、受保护下载（Axios blob，经 JWT 与统一 401 处理）与在线预览（与学员共用 `ResourcePreviewDialog`）。
- **教师端公告管理（2026-12-27 M2 新增）**：
  - `/teacher/announcements`：按课程分页查看公告，状态筛选；新建/编辑标题、正文、状态、置顶；快捷发布/撤回、星标置顶/取消置顶、删除；列表提示“草稿被置顶仍不会向学员显示”。公告读取只调用真实接口，不显示假数据。
- **分角色模块化路由/菜单（2026-12-26）**：`src/router/modules/{student,teacher,admin}.ts` 分别声明各角色路由与菜单（含 `owner/role/routes/menu`），`src/router/modules/index.ts` 汇总为 `roleRouteModules`；`src/config/menu.ts` 的 `getRoleMenu(role)` 按模块与 `order` 生成菜单，`WorkbenchLayout` 不再手工维护角色菜单。`status: 'available'` 的工作台菜单可点击；`pending-m1` 状态仍保留为未实现能力的占位机制，但当前三角色业务菜单均已开放、无待实现菜单。
- 当前菜单状态：管理员端（全部课程、题库与组卷、测验与成绩、成绩查询）、教师端（课程与教学团队、资源管理、公告管理、课程留言管理、题库与组卷、在线测验、成绩发布、成绩查询）、学员端（课程与选课、在线小测验、我的小测成绩、课程留言板、课程资源、课程公告）均为 `available` 并注册真实路由；`/register` 为公开路由，不在侧栏菜单中。
- `/403`：已登录但访问非本角色页面时由路由守卫进入，提供“返回我的工作台”和“切换账号”。
- `/404`：兜底未知路径。
- 登录态只在 `sessionStorage` 保存令牌（键 `spm.access-token`）；退出时清除令牌与 Pinia 用户状态。刷新页面后由 `/auth/me` 恢复并校验登录态。

## 实际技术栈与锁定版本

| 依赖 | 版本 | 用途 |
|:---|:---|:---|
| Vue | `3.5.47` | Composition API、`<script setup>` |
| TypeScript | `5.7.3` | 类型检查 |
| Vite | `6.4.6` | 开发服务器与构建 |
| `@vitejs/plugin-vue` | `5.2.4` | Vue SFC 编译 |
| Element Plus + Icons | `2.9.11` / `2.3.2` | 表单、按钮、提示、骨架等 UI |
| Vue Router | `4.6.5` | 路由、角色守卫 |
| Pinia | `2.3.1` | 登录态与用户状态 |
| Axios | `1.7.9` | 统一 HTTP 客户端与拦截器 |
| `markdown-it` | `14.1.0` | Markdown 在线预览渲染 |
| `DOMPurify` | `3.2.4` | 预览 HTML 严格白名单净化 |
| `pdfjs-dist` | `4.10.38` | 浏览器本地按页渲染 PDF（worker 随包构建，不依赖 CDN） |
| `vue-tsc` | `2.2.12` | Vue 类型检查 |

实际安装版本以 `package-lock.json` 为准；需要 Node.js 20 或更高版本、npm。`md-editor-v3` 仍未安装；课程介绍、公告正文继续以纯文本安全展示，资源在线预览使用 `markdown-it` + `DOMPurify`（Markdown）与 `pdfjs-dist`（PDF）。成绩仅做在线小测的核定、发布、查询与核对，不含成绩统计/导出页面。

## 目录结构（实际）

```text
frontend/
├── package.json
├── package-lock.json
├── vite.config.ts
├── tsconfig.json
├── index.html
├── public/favicon.svg
└── src/
    ├── api/auth.ts               # 登录、注册、当前用户 API
    ├── api/course.ts             # 课程/章节/教学团队/选课 API 封装
    ├── api/resource.ts           # 资源策略/列表/更新/删除、分片会话/断点续传、blob 下载与预览 API
    ├── api/announcement.ts       # 公告列表/创建/编辑/删除/置顶 API
    ├── api/message.ts            # 课程留言列表/发表回复/删除 API
    ├── api/question.ts           # 题库/导入/组卷/试卷 API 封装
    ├── api/exam.ts               # 测验/答卷/批改/发布/成绩 API 封装
    ├── config/menu.ts            # 按角色模块生成菜单；pending-m1 项不可点击
    ├── config/workbench.ts       # 三个角色工作台的说明文案
    ├── components/ErrorState.vue # 403/404 共用展示
    ├── components/exam/ExamShell.vue # 学员与教师测验页面共用外壳
    ├── components/preview/ResourcePreviewDialog.vue # 学员/教师资源在线预览弹窗（状态轮询、PDF/Markdown、错误与下载降级）
    ├── composables/usePdfViewer.ts # pdfjs-dist 按页 canvas 渲染、翻页/跳页/缩放、取消与资源释放
    ├── layouts/WorkbenchLayout.vue
    ├── router/index.ts           # 聚合角色模块路由、登录/角色守卫、标题
    ├── router/modules/types.ts   # 角色模块、路由、菜单项类型
    ├── router/modules/index.ts   # 模块汇总 roleRouteModules
    ├── router/modules/public.ts  # /login、/register、/403、404 等公共路由
    ├── router/modules/student.ts # 学员路由/菜单（owner 朱文清）
    ├── router/modules/teacher.ts # 教师路由/菜单（owner 黄琦铮）
    ├── router/modules/admin.ts   # 管理员路由/菜单（owner 王浩天）
    ├── router/meta.d.ts          # RouteMeta 类型扩展
    ├── stores/index.ts           # Pinia 实例
    ├── stores/auth.ts            # token、user、登录/刷新/退出
    ├── types/                    # ApiResponse、角色/用户等类型
    ├── utils/request.ts          # Axios 实例、统一响应与 401/403 处理
    ├── utils/session.ts          # sessionStorage 令牌读写
    ├── utils/studentCourse.ts    # 学员课程接口的错误识别、分页扫描与纯文本章节工具
    ├── utils/roleView.ts          # 教师/管理员共用视图的角色化路由名、返回入口与文案配置
    ├── utils/markdown.ts          # markdown-it + DOMPurify 安全渲染（链接/图片协议白名单）
    ├── views/
    │   ├── RootRedirectView.vue  # 入口按登录态/角色重定向
    │   ├── auth/LoginView.vue、RegisterView.vue
    │   ├── student/StudentWorkbenchView.vue、StudentCoursesView.vue、StudentCourseDetailView.vue、
    │   │             StudentResourcesView.vue、StudentAnnouncementsView.vue、StudentExamView.vue、
    │   │             StudentGradesView.vue、StudentMessageBoardView.vue
    │   ├── teacher/TeacherWorkbenchView.vue、TeacherCourseView.vue、TeacherQuestionBankView.vue、
    │   │             TeacherResourceView.vue、TeacherAnnouncementView.vue、TeacherExamView.vue、
    │   │             TeacherGradeView.vue、TeacherMessageManagementView.vue
    │   ├── admin/AdminWorkbenchView.vue、AdminCourseView.vue、AdminQuestionBankView.vue、
    │   │           AdminExamView.vue、AdminGradeView.vue
    │   └── error/ForbiddenView.vue、NotFoundView.vue
    ├── types/course.ts、resource.ts、announcement.ts、message.ts、question.ts、exam.ts # 课程/资源/公告/留言/题库/测验成绩类型
    ├── styles/main.css           # 全局样式与 Element Plus 主题变量
    ├── App.vue
    ├── env.d.ts
    └── main.ts
```

## 本地启动

需要先启动后端（`http://localhost:8080`），再启动前端。Windows PowerShell：

```powershell
Set-Location frontend
npm install
npm run dev
```

通用命令（Linux／macOS）：

```bash
cd frontend
npm install
npm run dev
```

访问 `http://localhost:5173/login`。Vite 固定 `5173` 端口（`strictPort`），仅将 `/api` 开发代理到 `http://localhost:8080`；前端 API 客户端只使用相对 `baseURL: '/api/v1'`，不硬编码后端物理地址、数据库路径或任何密钥。

> 默认代理目标始终是 `http://localhost:8080`。仅当本机 `8080` 被其它程序占用时，可在启动前设置后端 `SERVER_PORT` 并用 `SPM_DEV_PROXY_TARGET` 覆盖 Vite 代理目标（例如 `http://localhost:8081`）做本地排障/集成验证；该变量只作用于 Vite 配置，不进入浏览器端代码，不是验收默认地址。

类型检查与构建：

```powershell
npm run type-check   # vue-tsc --noEmit
npm run build        # vue-tsc --noEmit && vite build，产物在 frontend/dist/
```

`node_modules/`、`dist/`、Vite 缓存与 `*.tsbuildinfo` 已被根 `.gitignore` 忽略。

## 登录态、请求与路由约定

- **Pinia**：`useAuthStore` 保存 `token`、`user`、`initialized`、`loadingProfile`；`homePath` 按角色映射（`STUDENT → /student`、`TEACHER → /teacher`、`ADMIN → /admin`）。
- **Axios 请求拦截器**：每次请求从当前 `sessionStorage` 读取令牌并附加 `Authorization: Bearer <token>`；没有令牌时不发送空 Bearer。
- **Axios 响应拦截器**：校验统一响应结构 `code/message/data`；`code !== 0` 转为 `ApiError`；网络/超时返回可读提示。登录接口的 `401`（密码错误）保留在登录页展示，不触发全页跳转。
- **401 处理**：非登录请求返回 401 时清除 Pinia 登录态与 `sessionStorage` 令牌，已进入页面则跳回 `/login` 并标记登录失效；首次进入由路由守卫接管，避免重复导航。
- **403 处理**：统一拒绝为 `ApiError`，已登录且处于业务页面时跳转 `/403`；不把 403 错当成退出登录。
- **路由元数据**：`requiresAuth`、`roles`、`title`。未登录访问受保护页面跳转 `/login?redirect=...`；已登录但角色不匹配进入 `/403`；已登录再访问 `/login` 回到自己的 `homePath`。路由守卫只改善体验，真正的权限校验在后端。
- **模块边界**：路由与菜单只通过 `roleRouteModules` 聚合；新增 M1 页面时在对应角色模块注册真实路由并把菜单由 `pending-m1` 改为 `available`，后端接口未实现前不得改为可点击或写假数据。
- **真实身份展示**：登录时先保存后端登录响应中的账号；进入工作台时再通过 `GET /api/v1/auth/me` 回查，刷新页面也由守卫调用 `/me`。页面不内置用户名/角色假数据。
- **能力状态边界**：工作台只展示“当前登录身份”“业务能力状态（已开放 / 待实现）”“已落地基础能力”；教师端（课程/资源/公告/留言管理/题库/成绩）、学员端课程浏览/选课、在线测验/成绩、资源（含在线预览）、公告、留言板，以及管理员端全部课程/题库与组卷/测验与成绩/只读成绩查询均已开放；M2 规划的前端业务页面均已接入真实接口，不再保留待实现业务菜单。不会显示虚构课程、题目、成绩或统计。

## 角色入口

| 路径 | 角色 | 当前内容 |
|:---|:---|:---|
| `/login` | 未登录 | 登录表单；已登录访问会回到本人工作台；提供注册入口 |
| `/register` | 未登录 | 学员自助注册；成功后回到登录页并预填用户名 |
| `/student` | `STUDENT` | 学员工作台，真实身份来自 `/auth/me`；侧栏含课程与选课、在线小测验、我的小测成绩、课程留言板、课程资源、课程公告 |
| `/student/courses` | `STUDENT` | 课程浏览与选课：已发布课程列表、我的选课、搜索与选课 |
| `/student/courses/:courseId` | `STUDENT` | 课程详情：介绍、章节、教学团队与选课 |
| `/student/resources` | `STUDENT` | 课程资源：已发布资源筛选、原文件下载与在线预览 |
| `/student/announcements` | `STUDENT` | 课程公告：已发布公告、置顶排序与详情 |
| `/student/message-board` | `STUDENT` | 课程留言板：已选课程下拉、分页主留言/回复、发表、回复、删除本人留言 |
| `/student/exams` | `STUDENT` | 在线小测验：开始/继续答题、交卷 |
| `/student/grades` | `STUDENT` | 我的小测成绩：仅教师已发布记录 |
| `/teacher` | `TEACHER` | 教师工作台，真实身份来自 `/auth/me`；侧栏含课程与教学团队、资源管理、公告管理、课程留言管理、题库与组卷、在线测验、成绩发布与成绩查询 |
| `/teacher/courses` | `TEACHER` | 课程与教学团队：课程草稿/编辑/发布、章节树、Markdown 内容与团队全量维护 |
| `/teacher/questions` | `TEACHER` | 题库与组卷：题目维护/归档、`.xlsx` 分批导入、比例组卷与固化快照查看 |
| `/teacher/resources` | `TEACHER` | 课程资源：策略读取、SHA-256 分片上传/断点续传/秒传、编辑/发布/撤回/删除、受保护下载与在线预览 |
| `/teacher/announcements` | `TEACHER` | 课程公告：新建/编辑、发布/撤回、置顶、归档与删除 |
| `/teacher/messages` | `TEACHER` | 课程留言管理：按课程分页查看主留言/回复并删除有权留言（只读列表，无发表/回复入口） |
| `/teacher/exams` | `TEACHER` | 在线测验与批阅：测验管理、答卷列表、简答题批改 |
| `/teacher/grade-publish` | `TEACHER` | 小测成绩发布 |
| `/teacher/grades` | `TEACHER` | 小测成绩查询 |
| `/admin` | `ADMIN` | 管理员工作台，真实身份来自 `/auth/me`；侧栏含全部课程、题库与组卷、测验与成绩、成绩查询 |
| `/admin/courses` | `ADMIN` | 全部课程：跨课程管理课程/章节/教学团队 |
| `/admin/questions` | `ADMIN` | 题库与组卷：跨课程维护题库、导入、组卷与试卷快照 |
| `/admin/exams` | `ADMIN` | 测验与成绩：跨课程管理测验、查看答卷、批改与发布 |
| `/admin/grades` | `ADMIN` | 成绩查询：只读查询全部课程小测成绩与批改/发布状态 |
| `/403` | 任意 | 无权限说明与返回入口 |
| `/:pathMatch(.*)*` | 任意 | 404 页面 |

## 约定与相关文档

- 请求集中在 `src/api/`，组件不直接散写 Axios；字段、错误码与分页以 [OpenAPI v1.4.0](../docs/api/openapi-v1.yaml) 和 [API 文档说明](../docs/api/README.md) 为准。
- 演示账号与持久化/重启验证见[根 README 快速开始](../README.md#快速开始)。密码只由后端校验并只存 BCrypt 哈希，前端不保存明文密码。
- 已实现的教师端功能包括课程/章节/教学团队维护、资源分片/断点续传、下载与在线预览、公告发布置顶、课程留言管理、题库维护/批量导入/比例组卷、在线测验创建/发布/关闭、答卷查看、简答题人工批改与发布前改分、成绩确认发布与查询核对；学员端包括注册、课程浏览/选课、课程资源（含在线预览）、课程公告、在线测验/成绩与课程留言板页面；管理员端包括全部课程、题库与组卷、测验与成绩管理、只读成绩查询页面；全部调用真实接口。学员端在教师发布前不显示成绩。成绩只做在线小测验，不开发期末/预警，也不做成绩导入、汇总统计、导出。
- 页面主责见[项目启动会纪要暨技术路线决议 v1.3 修订稿](<../deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)（待组会追认，已发布基线为 v1.2）与[第二周周报](<../deliverables/SPM-8/week2/SPM-8 第二周周报（分工、进度与成本计划）.pdf>)；工程约定见[工程约定与 M1 开工前落实](../docs/engineering/README.md)。
