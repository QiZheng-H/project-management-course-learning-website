# SPM 在线学习网站

> 软件项目管理在线学习网站（Software Project Management Online Learning Website）  
> 《项目管理与过程实践》课程项目 · **SPM-8**

## 项目状态

| 项目 | 当前情况 |
|:---|:---|
| 当前阶段 | **M2 业务功能已全部实现并合并到 `main`**：学员自助注册、课程浏览与选课、课程资源（含在线预览）、课程公告、课程留言板，教师端课程留言管理，管理员端课程/题库/测验/成绩查询，以及文件转换与在线预览均已接入路由与菜单；OpenAPI v1.4.0 共 55/55 操作 `implemented`。2026-12-31 已确定 [M2 本地收尾范围与验收口径](docs/acceptance/M2-local-scope-decision.md)：本项目按本地可运行版本收尾，**不交付部署**；自动化回归、真实 LibreOffice/HTTP 端到端与真实浏览器三角色走查已完成。该本地口径不替代教师或组会正式验收签字，不能仅据 55 个接口宣称正式验收完成 |
| 管理基线 | 已完成第一次周报、第二次周报，并取得教师对 R04、R05、R10、R11 的需求确认。已发布基线为启动会决议 v1.2、需求确认记录 v1.0；2026-12-26 按分工及工时对调、R11 范围核减形成[启动会决议 v1.3 修订稿](<deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)、[需求确认记录 v1.1 修订稿](<deliverables/SPM-8/requirements/SPM-8 需求确认记录.md>)与[成本工作簿修订版](<deliverables/SPM-8/week2/SPM-8 成本计划与挣值跟踪表.xlsx>)，均待组会追认 |
| 应用代码 | **M1 31 个接口 + 黄琦铮 M2 资源/公告 18 个接口 + 留言板 3 个接口 + 文件转换/在线预览 3 个接口均已实现（共 55）**。后端全量 **89 个测试**：默认执行 86 个通过、3 个可选真实 LibreOffice 用例跳过；另显式开启 `SPM_REAL_LIBREOFFICE_TEST=true` 实跑 3 个真实转换用例全部通过。最终主线 `npm ci` 后前端 `type-check` 与 `build` 通过（1650 个模块）；OpenAPI 修正错误响应枚举后通过 Redocly CLI 2.94.0 `minimal` 校验（valid，0 warning/error）。教师端已有“课程与教学团队”“资源管理”（SHA-256、分片上传、断点续传/秒传、草稿/发布/撤回、受保护下载与在线预览）、“公告管理”、“课程留言管理”（`/teacher/messages`）页面；学员端已有自助注册、课程浏览/详情/选课、资源区（已发布资源筛选、下载与在线预览）、公告栏、在线测验/成绩和“留言板”页面，路由与菜单均已接入。管理员端已有“全部课程”“题库与组卷”“测验与成绩”“成绩查询”四个真实页面（`/admin/courses`、`/admin/questions`、`/admin/exams`、`/admin/grades`），复用教师/管理员共用接口并按 `ADMIN` 全课程范围工作，成绩查询页为只读。**文件转换与在线预览（王浩天 1.3.4）已实现**：`.docx/.pptx` 经 LibreOffice Headless 转 PDF 后由 `pdfjs-dist` 展示，`.md` 经 `markdown-it` + `DOMPurify` 安全渲染；`.doc/.ppt` 不在默认支持范围。预览缓存与任务状态不建数据库表，资源服务仍采用 V4 迁移、留言板采用 V5 迁移（`message` 表）。系统测试与真实浏览器走查记录见[M2 在线预览系统测试](docs/acceptance/M2-online-preview-system-test.md)、[M2 资源与公告系统测试](docs/acceptance/M2-resource-announcement-system-test.md)、[M1 课程选课系统测试](docs/acceptance/M1-course-system-test.md)与[M1 测验成绩系统测试](docs/acceptance/M1-exam-grade-system-test.md) |
| D4 预研结论 | **已完成真实转换与渲染，并已由 1.3.4 正式集成**：[LibreOffice 预览预研](docs/research/D4-LibreOffice预览预研.md)。实测 LibreOffice `26.2.4.2`：`.docx`、`.pptx` 可转为可读静态 PDF；`.doc`、`.ppt` 仅 LibreOffice 往返样例，**部分支持**并有退化，真实 MS Office 旧文件待验证；Markdown 路线为 `markdown-it` + `DOMPurify`，现已正式集成。后端集成、字体/部署与 Q-01 建议见报告；Linux/Docker 运行环境未实测，不能用下载替代在线预览验收 |
| 下一里程碑 | **M2 本地收尾完成**：功能实现、自动化回归、真实转换/HTTP 端到端与真实浏览器三角色走查已完成；按[本地收尾口径](docs/acceptance/M2-local-scope-decision.md)不交付部署，未来如启动部署、上线或正式验收另行立项补充证据 |
| 团队与周期 | 4 人 · 28 天 · 2 个 14 天冲刺 · 以敏捷为主、预测为辅的混合型生存期模型 |

## 项目简介

SPM 是一个面向课程教学的 B/S 在线学习网站，分为学员端和教师端：

- **学员端**：课程浏览（课程介绍、课程内容、教学团队）、用户账户、选课、资源区、在线测试、留言板、公告栏。
- **教师端**：登录与权限、课程内容编辑、资源与公告管理、题库维护与批量导入、按比例组卷、批改与手动打分（简答题必须教师批改）、小测验成绩确认发布与查询。
- **服务端**：用户与权限服务、课程与资源服务、测试与成绩服务、文件转换与预览服务。
- **范围外**：移动端 App、实时直播与音视频点播、在线支付与第三方平台对接、学情大数据分析；退选课与成绩邮件通知已裁剪；成绩只做在线小测验，**不做期末成绩、加权总评与预警功能，也不做成绩导入、汇总统计、导出**。

项目的范围、进度与成本基线见[第二周周报（分工、进度与成本计划）](<deliverables/SPM-8/week2/SPM-8 第二周周报（分工、进度与成本计划）.pdf>)（历史快照）及[成本计划与挣值跟踪表 v1.3 修订版](<deliverables/SPM-8/week2/SPM-8 成本计划与挣值跟踪表.xlsx>)；教师 2026-12-17 对 R04、R05、R10、R11 的确认结果见[需求确认记录](<deliverables/SPM-8/requirements/SPM-8 需求确认记录.md>)，与早期周报的待定表述不一致时以该记录为准。

## 团队与分工

| 成员 | 角色 | 主责范围 |
|:---|:---|:---|
| 朱文清 | 项目经理／产品与文档负责人 | 范围、进度、成本与文档；学员端课程浏览、选课、留言板、公告栏；组织评审与验收 |
| 王浩天 | 技术负责人／后端与数据 | 架构与接口规范、数据库、用户与权限服务、文件转换与预览服务；学员端账户与资源区 |
| 黄琦铮 | 教师端负责人／全栈 | 教师端登录权限、课程内容编辑、资源公告管理、题库维护与组卷、批改；课程与资源服务 |
| 朱家琦 | 测试与部署负责人／全栈 | 学员端在线测试、小测成绩核定/发布与查询核对、测试与成绩服务、部署运维；执行系统测试并记录缺陷 |

> 每个工作包只有一个主责人；接口联调、交叉测试和验收演示由全员参与。完整分工见[项目启动会纪要暨技术路线决议](<deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)。

## 技术路线

| 层面 | 选型 |
|:---|:---|
| 架构 | B/S 前后端分离；Vue 3 单页应用 + Spring Boot 模块化单体 + H2 嵌入式文件数据库；不做微服务、不设独立数据库服务 |
| 前端 | Vue 3 + TypeScript + Vite + Element Plus + Vue Router + Pinia + Axios |
| 后端 | Java 17 LTS + Spring Boot 3 + Maven + MyBatis-Plus + Spring Security + JWT + Flyway + SpringDoc OpenAPI 3 |
| 数据库 | H2 2.x 嵌入式文件模式，随后端进程启动、单文件持久化；无需安装或单独启动，表结构由 Flyway 迁移脚本版本化管理 |
| 文件与预览 | 服务器本地持久化目录存文件；LibreOffice Headless 将 Office 文档转 PDF；`pdfjs-dist` 预览；Markdown 经 `DOMPurify` 净化后渲染 |
| 部署与运维 | 单台 Linux 服务器 + Nginx + Docker Compose（内嵌 H2，无数据库容器）；生产环境 HTTPS；H2 数据文件与上传目录每日备份 |

技术路线的完整依据、模块边界、接口与安全约定见[项目启动会纪要暨技术路线决议 v1.3 修订稿](<deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)；v1.2 仍为已发布的执行基线，v1.3 待组会追认。

## 目录结构

```text
.
├── frontend/                  # Vue 3 + TypeScript + Vite 单页应用（教师课程/资源/公告/题库/测验/留言管理页面；学员注册/课程选课/资源/公告/测验/成绩/留言板页面；管理员课程/题库/测验/成绩页面；PDF/Markdown 在线预览）
├── backend/                   # Spring Boot 3 模块化单体（认证、课程/选课、资源/公告、留言板、题库/组卷/测验/批改/成绩、文件转换与预览、H2、集成测试）
├── deploy/                    # Dockerfile、Nginx（HTTP/HTTPS）、Docker Compose、环境变量模板与备份恢复脚本
├── tools/preview-spike/       # D4 可复现样例生成、转换与健壮性实验脚本及小型合成样例（不是 M1 业务代码）
├── docs/                      # 工程文档
│   ├── api/                   # OpenAPI 3 接口契约 v1.4.0（55 个操作全部已实现）
│   ├── acceptance/            # D3 技术自检、M1 开工前落实记录、M1 课程/成绩、M2 资源公告与在线预览系统测试
│   ├── engineering/           # 组内工程约定与跨模块课程访问接口约定
│   ├── database/              # M1/M2 核心 ER 图、表清单、状态机与迁移说明
│   ├── research/              # D4 资源在线预览预研报告及 5 张精选渲染证据图
│   └── README.md              # 工程文档导航
├── deliverables/              # 课程过程交付物（按组别、周次归档）
│   └── SPM-8/
│       ├── kickoff/           # 项目启动会纪要、技术路线决议
│       ├── requirements/      # 教师需求确认记录与需求基线
│       ├── week1/             # 第一次周报：生存期模型与范围计划
│       └── week2/             # 第二次周报：分工、进度与成本计划
├── .editorconfig              # 编辑器编码与缩进约定
├── .gitattributes             # 文本换行与二进制文件约定
├── .gitignore                 # 忽略依赖、构建产物、密钥与运行数据
└── README.md                  # 项目总览（本文件）
```

> 运行后会在仓库根目录自动生成 `data/spm.mv.db`（H2 嵌入式文件数据库）；`data/`、`*.mv.db`、`*.trace.db` 与 `*.lock.db` 均不入库。

各工程目录的职责与约定见：[前端说明](<frontend/README.md>) · [后端说明](<backend/README.md>) · [部署说明](<deploy/README.md>) · [工程文档导航](<docs/README.md>)。

## 文档导航

| 文档 | 内容 |
|:---|:---|
| [SPM-8 需求确认记录 v1.1 修订稿](<deliverables/SPM-8/requirements/SPM-8 需求确认记录.md>) | R04、R05、R10、R11 的教师确认结论、对设计与验收的影响、仍需细化的 Q-01～Q-05；v1.1 补充 R11 核减落地与 M1 执行细化（待组会追认） |
| [项目启动会纪要暨技术路线决议 v1.3 修订稿](<deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>) | 启动会决议、分工与工作量（2026-12-26 对调及 R11 核减）、需求口径、技术路线（H2）、架构与模块边界、协作规则、D1—D4 首批行动、风险清单；v1.3 待组会追认 |
| [第一次周报（润色版）](<deliverables/SPM-8/week1/SPM-8 第一周周报（润色版）.pdf>) | 生存期模型选用、需求清单、WBS 与范围基准；另见[材料目录](<deliverables/SPM-8/week1/README.md>) |
| [第二次周报（分工、进度与成本计划）](<deliverables/SPM-8/week2/SPM-8 第二周周报（分工、进度与成本计划）.pdf>) | 四人分工、26 个工作包、M1/M2 冲刺计划、成本估算、预算与挣值控制；另见[材料目录](<deliverables/SPM-8/week2/README.md>) |
| [成本计划与挣值跟踪表 v1.3 修订版](<deliverables/SPM-8/week2/SPM-8 成本计划与挣值跟踪表.xlsx>) | 成本估算（256 人时 / 7,680 元）、成本预算（基准 308 人时 / 9,240 元，总预算 312 人时 / 9,360 元）、挣值跟踪（PV 已重算）、使用说明 |
| [D3 技术自检记录](docs/acceptance/D3-self-check.md) | 2026-12-17 复测：后端 27 个测试、前端类型检查与构建、临时 H2 文件真实登录/权限/重启持久化、运行时 3 个认证路径；非教师验收签字 |
| [D4 LibreOffice 预览预研报告](docs/research/D4-LibreOffice预览预研.md) | 真实转换矩阵（退出码、首轮/重复耗时、页数、PDF 大小、保真度）、失败/并发/超时证据、部署依赖与 M2 集成建议、Q-01 回答建议 |
| [M1 开工前落实记录](docs/acceptance/M1-readiness-checklist.md) | 2026-12-26 对照待确认清单逐项记录已完成项、回归命令与结果、仍需教师/组会追认的事宜 |
| [API 契约 v1.4.0](docs/api/openapi-v1.yaml) | 55 个操作：**全部已实现**（M1 认证/课程/题库/测验/成绩 31 + M2 资源 12、公告 6、留言板 3、在线预览 3）；统一响应、鉴权、分页、错误码、资源分片/秒传、置顶/发布规则、留言板单层回复与删除权限、预览状态机及示例 |
| [ER 图与数据基线](docs/database/ER.md) | Mermaid `erDiagram`、24 张业务表说明（M1 19 + M2 资源/公告 4 + 留言 1）、状态机、组卷比例/导入/分片/留言结构、迁移与边界 |
| [工程文档导航](<docs/README.md>) | 工程文档索引与编写约定 |

## 快速开始

> **当前可用范围：M1 全部 31 个接口 + M2 的课程资源/公告 18 个接口 + 留言板 3 个接口 + 在线预览 3 个接口（共 55）。** 教师端已有“课程与教学团队”“题库与组卷”“资源管理”（`.docx/.pptx/.md`，SHA-256、分片上传、断点续传/秒传、发布/撤回、受保护下载与在线预览）、“公告管理”、“课程留言管理”（`/teacher/messages`）以及测验/批改/成绩页面；学员端已有自助注册（`/register`）、课程浏览/详情/选课（`/student/courses`）、资源区（`/student/resources`，含在线预览）、公告栏（`/student/announcements`）、在线测验/成绩与“留言板”页面（`/student/message-board`）；管理员端已有课程、题库、测验与成绩查询页面（`/admin/courses`、`/admin/questions`、`/admin/exams`、`/admin/grades`），路由与菜单均已接入。本地基础运行只需 **JDK 17** 与 **Node.js 20+（含 npm）**；**Office（`.docx/.pptx`）在线预览还需要本机或服务器可用的 LibreOffice Headless**（默认自动探测 PATH/常见安装位置，也可用 `SPM_PREVIEW_LIBREOFFICE_EXECUTABLE` 指定 `soffice.com`/`soffice` 绝对路径），Markdown 预览无需 LibreOffice。H2 2.x 是后端依赖、随进程自动启动并写入仓库根目录 `data/`，资源文件在 `SPM_STORAGE_ROOT`（默认 `data/files`），预览缓存与临时工作目录在 `SPM_PREVIEW_CACHE_ROOT` / `SPM_PREVIEW_WORK_ROOT`（默认 `data/preview`、`data/preview-work`），**无需安装 MySQL/H2、无需 Docker、无需启动数据库容器、无需手动建库**。启动顺序为：后端（首次自动执行 Flyway）→ 前端。

### 1. 检查环境

Windows PowerShell：

```powershell
# 在仓库根目录执行；若默认 java 不是 17，请将 JAVA_HOME 指向本机 JDK 17（Maven Wrapper 以 JAVA_HOME 为准）
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
& "$env:JAVA_HOME\bin\java.exe" -version
Set-Location backend
.\mvnw.cmd -version
Set-Location ..
node --version   # 需要 v20 或更高
npm --version
```

通用命令（Linux／macOS，JDK 17 与 Node.js 20+ 已安装并在 PATH 中）：

```bash
java -version
cd backend && sh ./mvnw -version && cd ..
node --version && npm --version
```

> 本机若没有全局 `mvn` 不影响启动；项目已包含 Maven Wrapper（Maven 3.9.9），首次运行会自动准备该 Maven 版本。

### 2. 准备本地开发环境变量

Windows PowerShell：

```powershell
Copy-Item deploy\.env.example deploy\.env
# 建议编辑 deploy/.env，至少把 SPM_JWT_SECRET 与 SPM_DB_PASSWORD 换成自己的本地随机值
```

通用命令：

```bash
cp deploy/.env.example deploy/.env
```

- `deploy/.env` 仅用于本地开发/演示，已被 `.gitignore` 忽略，**不要提交**。`deploy/.env.example` 中的值只是本地占位，不是生产密钥。
- 以 `dev` 配置从 `backend/` 或仓库根目录启动时，后端会自动读取 `../deploy/.env` 或 `./deploy/.env`；也可以不创建文件，直接通过操作系统环境变量注入同名变量（环境变量优先）。
- `SPM_JWT_SECRET` 至少 32 字节；`SPM_DB_PATH=./data/spm` 的相对路径按**仓库根目录**解析；`SPM_DB_USERNAME`、`SPM_DB_PASSWORD` 是本地 H2 文件库的账号/口令，重启须保持一致。`SPM_STORAGE_ROOT=./data/files` 是资源文件本地持久化目录（与 H2 文件一起备份）；该目录不应对 Nginx 静态暴露。可选 `SPM_STORAGE_MAX_FILE_SIZE_BYTES`（默认 52428800、单文件 50 MiB）、`SPM_STORAGE_CHUNK_SIZE_BYTES`（默认 5242880、分片 5 MiB）、`SPM_STORAGE_ALLOWED_EXTENSIONS`（默认 `.docx,.pptx,.md`，Q-01 仍待教师确认）。
- 预览可选配置：`SPM_PREVIEW_CACHE_ROOT`（默认 `./data/preview`）、`SPM_PREVIEW_WORK_ROOT`（默认 `./data/preview-work`）、`SPM_PREVIEW_MAX_CONCURRENCY`（2）、`SPM_PREVIEW_QUEUE_CAPACITY`（8）、`SPM_PREVIEW_TIMEOUT`（60s）、`SPM_PREVIEW_MAX_ATTEMPTS`（2）、`SPM_PREVIEW_MAX_SOURCE_BYTES`（50 MiB）、`SPM_PREVIEW_MAX_PDF_BYTES`（100 MiB）、`SPM_PREVIEW_MAX_PDF_PAGES`（500）、`SPM_PREVIEW_CONVERTER_VERSION`（默认 `26.2.4`，升级 LibreOffice/字体验证后应调整以失效旧缓存）与 `SPM_PREVIEW_LIBREOFFICE_EXECUTABLE`（留空自动探测，亦可用 `SPM_SOFFICE`）。缓存与临时目录不需要随数据库备份，但应位于受控可写数据盘，不对外静态暴露。

### 3. 启动后端（终端 A，先启动）

Windows PowerShell：

```powershell
Set-Location backend
.\mvnw.cmd spring-boot:run
```

通用命令：

```bash
cd backend
sh ./mvnw spring-boot:run
```

首次启动会自动创建 `data/spm.mv.db` 并执行 Flyway：`V1__init.sql`（19 张基线业务表与角色字典）→ `V2__dev_seed.sql`（仅 dev/test 的演示账号）→ `V3__exam_demo_seed.sql`（仅 dev/test 的演示课程、题库、试卷与在线测验）→ `V4__resources_and_announcements.sql`（资源、分片上传、公告 4 张新表）→ `V5__course_messages.sql`（课程留言 1 张新表）。日志出现 `Started SpmApplication`、`Successfully applied 5 migrations` 即就绪。**启动命令需在 `backend/` 目录执行**（或通过环境变量显式提供全部配置）。

### 4. 启动前端（终端 B）

Windows PowerShell 与通用命令相同（在仓库根目录的新终端中执行）：

```powershell
Set-Location frontend
npm install
npm run dev
```

开发服务器固定使用 `5173` 端口，并把 `/api` 代理到 `http://localhost:8080`；前端代码不硬编码后端物理地址或密钥。构建与类型检查：

```powershell
npm run type-check
npm run build
```

### 5. 访问地址、端口与演示账号

| 服务／入口 | 地址或端口 |
|:---|:---|
| 前端登录页 | `http://localhost:5173/login` |
| 前端开发服务器 | `http://localhost:5173`（Vite，端口 `5173`） |
| 后端 API | `http://localhost:8080`（端口 `8080`） |
| Actuator 健康检查 | `http://localhost:8080/actuator/health`（公开，返回 `{"status":"UP"}`） |
| Swagger UI | `http://localhost:8080/swagger-ui.html`（展示已注册的 55 个业务接口） |
| OpenAPI JSON（运行时） | `http://localhost:8080/v3/api-docs` |
| H2 文件数据库 | 仓库根目录 `data/spm.mv.db`；**嵌入式，无独立端口、无管理页面** |

仅用于本地开发/演示的种子账号（密码在数据库中只存 BCrypt 哈希；**生产配置不加载演示种子**）：

| 用户名 | 明文演示密码 | 角色 | 登录后入口 |
|:---|:---|:---|:---|
| `student01` | `Student@123` | `STUDENT` | `/student` 学员工作台 |
| `teacher01` | `Teacher@123` | `TEACHER` | `/teacher` 教师工作台 |
| `admin01` | `Admin@123` | `ADMIN` | `/admin` 管理员工作台 |

### 6. 验证步骤

**页面演示：**

1. 打开 `http://localhost:5173/login`，用 `student01 / Student@123` 登录：应进入 `/student`，工作台显示真实用户名 `student01`、角色 `STUDENT` 和“已通过 `GET /api/v1/auth/me` 校验”。
2. 按 `F5` 刷新：`sessionStorage` 中的令牌仍有效，路由守卫经 `/auth/me` 校验后仍显示同一学员与角色。
3. 点击“退出登录”回到 `/login`；此时直接访问 `http://localhost:5173/student` 应被路由守卫拦截并跳回登录页。再用 `teacher01 / Teacher@123` 登录，应进入 `/teacher` 教师工作台并显示 `TEACHER`。
4. 已登录学员直接访问 `/teacher` 会进入 `403` 页面；访问不存在的路径显示 `404` 页面。
5. 用 `teacher01 / Teacher@123` 登录后，侧栏“课程与教学团队”可用：新建课程草稿、编辑基本信息/发布状态、增改删章节、全量维护教学团队。`V3__exam_demo_seed.sql` 已提供 `SPM-DEMO` 演示课程、3 道题、1 张试卷与 1 场测验，可先直接体验“题库与组卷”和“在线测验/成绩发布”。
6. “题库与组卷”可选择课程、新增/编辑/归档题目、用 `.xlsx` 批量导入并查看逐行错误、按题量/分值比例组卷。组卷结果会显示试卷编号与固化快照，随后在“在线测验”中填写该课程编号与试卷编号创建测验；完整页面操作说明见[前端说明](frontend/README.md)。
7. 侧栏“资源管理”可选择课程，上传 `.docx/.pptx/.md`（浏览器计算 SHA-256；按服务端分片上传，可中断后继续，内容已存在时秒传），在列表编辑、下载、预览、发布/撤回、删除。新资源默认草稿，发布后学员 API 才可见并可下载原文件；教师与学员资源列表的“预览”按钮打开在线预览弹窗，`.docx/.pptx` 转 PDF 后按页查看，`.md` 安全渲染，转换失败或超时可下载原文件降级。首次 Office 预览需等待 LibreOffice 冷启动转换（本机实测约十余秒）；若返回“转换服务不可用”之类的提示，请检查 LibreOffice 是否已安装或 `SPM_PREVIEW_LIBREOFFICE_EXECUTABLE` 配置。
8. 侧栏“公告管理”可新建公告草稿、编辑、发布/撤回、置顶/取消置顶、归档与删除；置顶只影响排序，草稿被置顶也不会向学员公开。学员端侧栏“课程资源”“课程公告”已接入：可分别查看已选课程的已发布资源、在线预览或下载原文件，并查看已发布公告与置顶公告及详情。
9. 学员端侧栏“课程留言板”（`/student/message-board`）从“我的已选课程”下拉选择课程，分页查看主留言及其回复，可发表主留言、对主留言回复、删除本人留言；作者只由登录令牌决定；非课程可见者访问返回 404，可见但无权限删除他人留言返回 403。教师端侧栏“课程留言管理”（`/teacher/messages`）复用同一套留言查询/删除接口，按教学团队所属课程分页查看主留言与回复并删除有权删除的留言，**不提供发表/回复入口**；删除权限由后端按作者本人或 `CourseAccessService.canManageCourse`（课程负责人、管理员）判定，普通授课教师只能删除本人留言，不能越权删除他人留言。
10. 用 `admin01 / Admin@123` 登录：应进入 `/admin` 管理员工作台；侧栏“全部课程”“题库与组卷”“测验与成绩”“成绩查询”四个菜单均已开放并指向 `/admin/courses`、`/admin/questions`、`/admin/exams`、`/admin/grades`。全部课程页可查看、创建和编辑全部课程及章节/团队，新建课程不会把管理员伪造成教学团队负责人；题库与组卷页可选择全部课程维护题目、导入与组卷；测验与成绩页可跨课程筛选并进入批改/发布；成绩查询页为只读，不显示“确认发布”按钮，并可按 `PENDING_REVIEW` 筛选待人工批改答卷。

**接口快速验证（Windows PowerShell，先保持后端运行）：**

```powershell
(Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health').status

$login = Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/v1/auth/login' `
  -ContentType 'application/json' `
  -Body '{"username":"student01","password":"Student@123"}'
$token = $login.data.token

$me = Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/auth/me' `
  -Headers @{ Authorization = "Bearer $token" }
$me.data | ConvertTo-Json -Depth 4

# 学员自助注册（公开；成功返回 201，不自动登录；重复用户名返回 409 / 40901）
$newUser = Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/v1/auth/register' `
  -ContentType 'application/json' `
  -Body '{"username":"student02","password":"Student@456","displayName":"新同学"}'
$newUser.data | ConvertTo-Json -Depth 4

try { Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/auth/me' } catch { "未登录 -> HTTP $([int]$_.Exception.Response.StatusCode)" }
try { Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/auth/admin/access-check' -Headers @{ Authorization = "Bearer $token" } } catch { "学员访问管理员探针 -> HTTP $([int]$_.Exception.Response.StatusCode)" }
```

期望结果：健康检查 `UP`；登录返回 `code=0` 与 `token`；`/auth/me` 返回 `student01`、`演示学员`、`roles=["STUDENT"]`；注册成功返回 `201`、`code=0` 且 `roles=["STUDENT"]`；未登录访问返回 `401`，学员访问 ADMIN 探针返回 `403`。注册会写入当前本地开发库，重复执行会返回 `409`，如需干净演示请按“常见问题”重置本地演示数据。

**持久化验证：**

1. 用任一演示账号登录成功后，在终端 A 按 `Ctrl+C` 停止后端，再执行 `.\mvnw.cmd spring-boot:run` 重启。
2. 重启时应看到 Flyway 校验已应用的迁移（`Schema ... is up to date`，不会重复建表或重复写入账号）；再次用同一账号登录仍成功，说明使用的是同一个 `data/spm.mv.db` 文件。
3. 后端自动化测试使用独立内存库 `jdbc:h2:mem:spm_test`，不会读写该开发数据文件。

### 7. 常见问题

- **`java -version` 显示 1.8，但已安装 JDK 17**：Maven Wrapper 以 `JAVA_HOME` 为准。将当前 PowerShell 的 `$env:JAVA_HOME` 指向 JDK 17 安装目录，再用 `.\mvnw.cmd -version` 确认 `Java version: 17.x`。
- **启动报缺少 `SPM_JWT_SECRET` 或 `SPM_DB_USERNAME`**：未准备 `deploy/.env`，或从错误目录启动且没有导出环境变量。先执行 `Copy-Item deploy\.env.example deploy\.env`，再从 `backend/` 启动；`SPM_JWT_SECRET` 至少 32 字节。
- **提示 H2 文件被占用 / 无法打开数据库文件**：同一份 `data/spm.mv.db` 只允许一个后端进程打开。关闭重复的后端进程，不要同时启动两个 `spring-boot:run`。
- **端口被占用**：`8080` 被占用时先确认占用进程归属；若不能释放，可参考下一条临时改用其它端口。`5173` 被占用时 Vite 会因 `strictPort` 直接报错，请释放端口。H2 不占用任何端口。
- **确需临时改用其它后端端口**：默认端口和代理目标仍为 `8080`。仅本地排障时可在启动后端的终端设置 `$env:SERVER_PORT='8081'`，并在启动前端的终端设置 `$env:SPM_DEV_PROXY_TARGET='http://localhost:8081'`（详见 [前端说明](frontend/README.md)）；不要同时启动两个后端打开同一个 H2 文件。
- **前端提示“无法连接服务”**：确认后端已启动且 `http://localhost:8080/actuator/health` 返回 `UP`；开发环境的 `/api` 代理只在 `npm run dev` 时生效，重启一次前端开发服务器。
- **Swagger 能看到哪些接口**：运行时注册了契约的全部 55 个业务接口（M1 31 + M2 课程资源 12、课程公告 6、课程留言板 3、在线预览 3）；健康检查 `/actuator/health` 不在 OpenAPI 列表内。
- **Office 资源点击预览后一直失败**：确认后端运行环境能找到 LibreOffice Headless 可执行文件（默认探测 PATH/常见安装位置，可用 `SPM_PREVIEW_LIBREOFFICE_EXECUTABLE` 显式指定）；查看后端日志中的 `com.spm.preview` 输出与 `SPM_PREVIEW_TIMEOUT` 配置。Markdown 预览不依赖 LibreOffice。`.doc/.ppt` 不在默认支持范围，仍可上传下载原文件。
- **重置本地演示数据**：仅本地开发可先停止后端，再删除 `data/spm.mv.db`（或 `SPM_DB_PATH` 指向的文件），重新启动后端即可由 Flyway 自动重建；不要删除或提交他人的数据。

## 里程碑与当前任务

| 时间 | 里程碑／任务 | 完成标志 |
|:---|:---|:---|
| D1—D3 | 技术奠基：范围口径与需求确认结果纳入基线、OpenAPI v1、E-R 图、数据库迁移、可运行骨架 | 新人照 README 能启动前后端并连上数据库；演示账号登录鉴权链路贯通 |
| D4 | 资源预览技术预研 | 逐格式给出 Word、PPT 经 LibreOffice 转 PDF 的可行性、限制和实现方案，确保 Word、PPT、Markdown 均支持在线预览 |
| D1—D14 | 第 1 冲刺 → **M1** | 现场演示“学员自助注册 → 注册登录 → 浏览课程 → 选课 → 教师建题组卷（批量导入、按比例组卷）→ 学员答题 → 选择题自动评分 → 教师确认发布成绩 → 学员查询成绩”核心闭环；**现场验收包含自助注册** |
| D15—D28 | 第 2 冲刺 → **M2** | 完成全部工作包与已确认需求（含资源在线预览、简答题人工批改、在线小测成绩核定/发布/查询核对），不做期末、加权、预警与成绩导入/统计/导出；核心功能用例覆盖率 ≥80%，域名可访问、备份可恢复、验收归档 |

首批行动的主责人、截止时间和产出见技术路线决议 6.2 节（A-01—A-08）。

## 协作约定

- **接口先行**：`docs/api/openapi-v1.yaml` 是接口契约的唯一事实来源；接口变更提前 1 天公告并同步改文档。
- **分工负责**：每个工作包只有一个主责人；主责人对验收负责，协办人参与评审、联调和交叉测试。
- **节奏固定**：每天 10 分钟站会（昨天完成、今天计划、阻塞）；每周日 30 分钟周会，周报周日 24:00 前提交。
- **工时透明**：从 D1 起，每人每天按 WBS 编号记录实际人时，周日汇总到共享台账。
- **先评审再合并**：`main` 保持可运行；功能分支命名 `feat/<WBS>-<short-desc>`，合并前至少 1 人评审。
- **变更受控**：第 2 冲刺起不接受新增功能；技术路线在 D3 骨架验收后冻结，变更须经组会并更新文档版本。

详细规则见[技术路线决议第五章](<deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)。
