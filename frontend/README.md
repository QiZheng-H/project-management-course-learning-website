# frontend · 前端工程

> **状态：D3 可运行骨架已初始化。** 已实现登录页、学员/教师/管理员工作台、403/404、Pinia 登录态、Axios 统一封装与角色路由守卫。工作台目前是如实标注的占位页面，只展示经 `GET /api/v1/auth/me` 获取的真实账号与角色；课程、选课、题库、测验、成绩等业务页面属于 **M1 待实现**，没有以假数据冒充完成。

## 当前已实现

- `/login`：用户名/密码表单、参数校验、错误提示、登录后按角色跳转；密码错误时展示后端统一错误消息。
- `/student`、`/teacher`、`/admin`：三个角色工作台，共享布局，展示真实登录用户名 `username`、展示名称 `displayName`、角色代码与用户编号；明确列出尚未开放的后续能力。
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
| `vue-tsc` | `2.2.12` | Vue 类型检查 |

实际安装版本以 `package-lock.json` 为准；需要 Node.js 20 或更高版本、npm。`md-editor-v3`、`markdown-it`、`DOMPurify`、`ECharts` 等属于后续内容/资源/统计页面，本轮未安装、未伪造功能。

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
    ├── api/auth.ts               # 登录、当前用户 API
    ├── components/ErrorState.vue # 403/404 共用展示
    ├── layouts/WorkbenchLayout.vue
    ├── router/index.ts           # 路由表、登录/角色守卫、标题
    ├── router/meta.d.ts          # RouteMeta 类型扩展
    ├── stores/index.ts           # Pinia 实例
    ├── stores/auth.ts            # token、user、登录/刷新/退出
    ├── types/                    # ApiResponse、角色/用户等类型
    ├── utils/request.ts          # Axios 实例、统一响应与 401/403 处理
    ├── utils/session.ts          # sessionStorage 令牌读写
    ├── views/
    │   ├── RootRedirectView.vue  # 入口按登录态/角色重定向
    │   ├── auth/LoginView.vue
    │   ├── student/StudentWorkbenchView.vue
    │   ├── teacher/TeacherWorkbenchView.vue
    │   ├── admin/AdminWorkbenchView.vue
    │   └── error/ForbiddenView.vue、NotFoundView.vue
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
- **真实身份展示**：登录时先保存后端登录响应中的账号；进入工作台时再通过 `GET /api/v1/auth/me` 回查，刷新页面也由守卫调用 `/me`。页面不内置用户名/角色假数据。
- **占位边界**：工作台仅展示“当前登录身份”“后续业务能力（M1 待实现）”“已落地基础能力”；不会显示虚构课程、题目、成绩或统计。后续接入必须等后端接口与 `docs/api/openapi-v1.yaml` 同步落地。

## 角色入口

| 路径 | 角色 | 当前内容 |
|:---|:---|:---|
| `/login` | 未登录 | 登录表单；已登录访问会回到本人工作台 |
| `/student` | `STUDENT` | 学员工作台占位，真实身份来自 `/auth/me` |
| `/teacher` | `TEACHER` | 教师工作台占位，真实身份来自 `/auth/me` |
| `/admin` | `ADMIN` | 管理员工作台占位，真实身份来自 `/auth/me` |
| `/403` | 任意 | 无权限说明与返回入口 |
| `/:pathMatch(.*)*` | 任意 | 404 页面 |

## 约定与相关文档

- 请求集中在 `src/api/`，组件不直接散写 Axios；字段、错误码与分页以 [OpenAPI v1](../docs/api/openapi-v1.yaml) 和 [API 文档说明](../docs/api/README.md) 为准。
- 演示账号与持久化/重启验证见[根 README 快速开始](../README.md#快速开始)。密码只由后端校验并只存 BCrypt 哈希，前端不保存明文密码。
- 后续教师端功能包括课程内容编辑、题库批量导入、按比例组卷、简答题人工批改和成绩确认发布；学员端在教师发布前不显示成绩。成绩只做小测验，不开发期末/预警。
- 页面主责见[项目启动会纪要暨技术路线决议 v1.2](<../deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)与[第二周周报](<../deliverables/SPM-8/week2/SPM-8 第二周周报（分工、进度与成本计划）.pdf>)。
