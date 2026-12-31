# 工程文档导航

本目录存放研发阶段的技术文档与工程约定。**课程过程交付物**（周报、会议纪要、成本表等）仍按原约定归档在 [`deliverables/`](../deliverables/SPM-8/kickoff/README.md)，不移动、不重复存放。

## 文档索引（D3 自检、D4 实测、2026-12-31 M2 业务功能全部集成与本地收尾口径确定后）

| 文档 | 状态 | 位置／说明 |
|:---|:---|:---|
| 需求确认记录（R04、R05、R10、R11） | 教师确认（2026-12-17，v1.0 已发布）；**v1.1 修订稿待组会追认** | [SPM-8 需求确认记录.md](../deliverables/SPM-8/requirements/SPM-8%20需求确认记录.md)；v1.1 仅追加 R11 不做导入/汇总统计/导出及 M1 执行细化，教师原始确认未改写 |
| 项目启动会纪要暨技术路线决议 | v1.2 已发布（执行基线）；**v1.3 修订稿待组会追认** | [SPM-8 项目启动会纪要暨技术路线决议.md](../deliverables/SPM-8/kickoff/SPM-8%20项目启动会纪要暨技术路线决议.md)；2026-12-26 按黄琦铮↔朱文清分工/工时对调、R11 核减修订；数据库为 H2 2.x 嵌入式文件数据库 |
| 成本计划与挣值跟踪表 | **v1.3 修订版待组会追认** | [成本工作簿修订版](../deliverables/SPM-8/week2/SPM-8%20成本计划与挣值跟踪表.xlsx)｜[第二周周报及修订说明](../deliverables/SPM-8/week2/README.md)：估算 256 人时 / 7,680 元，基准 308 人时 / 9,240 元，总预算 312 人时 / 9,360 元，PV 已重算；实际成本与挣值待填 |
| 工程约定与接口设计 | **已落盘；B-05 已由课程模块最终实现并经矩阵测试（2026-12-27）** | [工程约定](engineering/README.md)（B-01～B-07、C-01～C-05、D 组约定）；[课程访问接口说明](engineering/cross-module-course-access.md)；**[M2 资源与公告设计约定](engineering/resource-announcement-design.md)**（存储、分片、校验、权限与 1.3.4 边界） |
| API 契约 v1.4.0 | **已更新并通过 YAML 解析、后端契约一致性测试与 Redocly 校验（2026-12-31 最终回归）** | [openapi-v1.yaml](api/openapi-v1.yaml)｜[API 说明](api/README.md)｜[变更记录](api/CHANGELOG.md)。**55 个操作全部已实现**（M1 31 + M2 资源 12 + 公告 6 + 留言板 3 + 在线预览 3）；无待实现操作；最终修正错误响应枚举后 Redocly CLI 2.94.0 `minimal` valid、0 warning/error |
| E-R 图与数据库设计 | **已产出并经 H2/Flyway 验证（D3；M2 增加 5 表）** | [database/ER.md](database/ER.md)：Mermaid ER 图、**24 张业务表**（含资源/分片/公告/课程留言）、状态机、比例/快照/导入/上传/留言说明、迁移边界 |
| 数据库迁移脚本 | **已落地（D3 + 1.3.3 dev 种子 + M2 V4 + 留言板 V5）** | `db/migration/V1__init.sql`（19 张 M1 基线表）；`db/migration/V4__resources_and_announcements.sql`（资源/分片/公告 4 表，dev/test/prod 共享）；`db/migration/V5__course_messages.sql`（课程留言 1 表，dev/test/prod 共享）；`db/dev/V2__dev_seed.sql`（演示账号）；`db/dev/V3__exam_demo_seed.sql`（演示课程/题库/试卷/测验） |
| 部署与运维说明 | **预部署配置保留为参考（静态校验通过，未实际启动）；本次本地收尾不交付部署** | [`deploy/README.md`](../deploy/README.md)、[`.env.example`](../deploy/.env.example)：Dockerfile、Nginx HTTP/HTTPS、Compose 基础/HTTPS 覆盖、`backup.sh`/`restore.sh`；本地开发无需 Docker，部署边界见[M2 本地收尾范围与验收口径](acceptance/M2-local-scope-decision.md) |
| 前端开发说明 | **三角色业务页面与资源在线预览全部完成并接入路由（2026-12-31）** | [`frontend/README.md`](../frontend/README.md)：登录/注册、三角色工作台、教师课程/资源/公告/留言管理/题库/测验页面、学员课程/资源/公告/测验/成绩/留言板页面、管理员全部课程/题库与组卷/测验与成绩/只读成绩查询页面、资源预览弹窗与 PDF/Markdown 渲染、路由模块、403/404、Pinia、Axios |
| 后端开发说明 | **55 个业务接口全部在 `main` 实现（2026-12-31）** | [`backend/README.md`](../backend/README.md)：H2、Flyway（V5）、统一响应/异常、JWT/BCrypt、课程访问、课程/资源/公告/留言板/题库/测验/成绩/文件转换与预览服务、**89 个测试**（默认 86 通过 + 3 个可选真实转换跳过，已另行实跑通过）、分片存储与校验、预览队列/缓存/PDF 校验 |
| 运行状态与演示账号 | 已更新（D3） | [根 README 快速开始](../README.md#快速开始)：H2 文件位置、启动/验证命令、演示账号、常见问题 |
| D3 技术自检记录 | **已实测通过（2026-12-17）** | [D3-self-check.md](acceptance/D3-self-check.md)：27 个后端测试、前端类型检查与构建、临时 H2 文件真实登录纵切、重启持久化、401/403、运行时仅 3 个认证路径、忽略规则；**技术自检，不是教师验收签字** |
| M1 开工前落实记录 | **已实测并归档（2026-12-26）** | [M1-readiness-checklist.md](acceptance/M1-readiness-checklist.md)：待确认清单逐项状态、新增注册 API、角色模块化、33 个后端测试、前端构建、契约校验、需教师/组会追认事项；**技术自检，不是教师验收签字** |
| 1.3.3 系统测试与缺陷记录 | **本地自动化与静态验证通过（2026-12-26）；Docker/HTTPS/恢复演练未执行** | [M1-exam-grade-system-test.md](acceptance/M1-exam-grade-system-test.md)：38 个后端测试、前端类型检查/构建、Redocly、Compose/Shell 静态校验；缺陷 `DEF-133-001` 已关闭，残余风险 6 项 |
| 1.3.2 课程与选课系统测试记录 | **本地自动化、静态与教师端 Chromium 冒烟通过（2026-12-27）** | [M1-course-system-test.md](acceptance/M1-course-system-test.md)：45 个后端测试（新增课程矩阵 7 个）、前端 type-check/build、Redocly、真实浏览器教师流程；M2 与完整浏览器 E2E 未完成 |
| M2 资源与公告系统测试记录 | **本地自动化、静态与真实 Chrome 断点续传冒烟通过（2026-12-27）** | [M2-resource-announcement-system-test.md](acceptance/M2-resource-announcement-system-test.md)：54 个后端测试（资源 6、公告 3）、前端 type-check/build、Redocly、断网续传/发布/下载/置顶冒烟；预览/学员页面未实现 |
| M2 在线预览系统测试记录 | **自动化、真实 LibreOffice/HTTP 端到端与真实浏览器三角色人工走查通过（2026-12-31）；自动化 E2E 不列为本地待办** | [M2-online-preview-system-test.md](acceptance/M2-online-preview-system-test.md)：89 个后端测试（默认 86 通过、3 个可选真实转换跳过；显式开启后 3 个真实转换通过）、Redocly valid、最终 1650 模块构建、真实 docx/pptx 转换、HTTP 202→READY/权限/Markdown/缓存端到端、32 个 Markdown XSS 负例；真实浏览器走查覆盖三端资源预览/发布、留言发表与确认删除、管理员四页面；记录已知限制 |
| M2 本地收尾范围与验收口径 | **已确定（2026-12-31）；项目内部本地口径，非教师/组会签字** | [M2-local-scope-decision.md](acceptance/M2-local-scope-decision.md)：按项目成员授权不部署，固定现有 55 操作与三角色页面；明确预览支持 `.docx/.pptx/.md`、不支持 `.doc/.ppt`、工程默认上限、单实例本地运行、人工走查与自动化 E2E/Docker/Linux/生产事项的边界 |
| D4 资源预览技术预研 | **已完成真实转换与渲染（2026-12-17，Windows 本机；Linux/Docker 未验证）** | [D4-LibreOffice预览预研.md](research/D4-LibreOffice预览预研.md)：LibreOffice 26.2.4.2；`.docx/.pptx` 实测支持静态只读 PDF，`.doc/.ppt` 仅 LO 往返样例且部分支持，Markdown 路线确认未实现；结论、失败形态、性能、部署与集成建议 |
| D4 复现脚本与样例 | **已落盘（小型合成样例）** | [`tools/preview-spike/`](../tools/preview-spike/README.md)：样例生成器、真实转换/失败/并发/超时清理脚本、小样例；安装包、PDF、日志等不计入交付 |
| 测试与验收记录 | D3 与 M1 开工前技术自检见上；课程历史归档沿用周报目录 | `deliverables/SPM-8/week<N>/`；2026-12-26 仅更新 week2 成本说明/工作簿及需求、启动会修订稿并保留历史基线，教师原始确认内容未改写 |

## 事实来源与实现状态

- 需求与验收以《SPM-8 需求确认记录》和《项目启动会纪要暨技术路线决议》为准：已发布基线为需求确认记录 v1.0、启动会决议 v1.2；2026-12-26 修订稿 v1.1/v1.3 待组会追认。R11 只做在线小测成绩的核定、发布、查询与核对，不做期末成绩、加权总评、预警与成绩导入/汇总统计/导出；题型只有选择题与简答题，选择题自动评分、简答题只能教师人工批改，成绩须经教师确认发布后学员才可查询；题库需批量导入、组卷有比例约束、组卷后固化快照。正式接口以 OpenAPI v1.4.0 为唯一事实来源（M1 31 + M2 资源/公告 18 + 留言板 3 + 预览 3 =55 操作 implemented；B-05 已由课程模块最终实现并完成矩阵测试，B-07 管理员全课程范围仍待组会追认）。
- 数据库统一采用 **H2 2.x 嵌入式文件模式**：dev 文件落在仓库根 `data/`，无数据库端口、无外部数据库服务/容器；测试用独立内存 H2。迁移脚本只用 H2 与 Flyway 支持的标准 SQL。**不得恢复 MySQL 或其它外部数据库依赖。**
- 运行时已实现契约全部 **55 个业务接口**：M1 31 个 + M2 资源 12 个、公告 6 个、留言板 3 个、在线预览 3 个；与 OpenAPI 的 `implemented` 集合一致（`InfrastructureIntegrationTest` 断言，并断言 55 个操作全部 implemented）。教师端课程/资源（含预览）/公告/留言管理/题库/测验页面、学员端注册、课程选课、资源（含预览）、公告、测验/成绩、留言板页面，以及管理员端全部课程/题库与组卷/测验与成绩/只读成绩查询页面均调用真实接口，不展示假数据；三角色业务菜单均已接入。
- 1.3.2 资源元数据、分片上传与公告已进入 ER V4、OpenAPI v1.2.0；留言板（1.1.6，陈宏宇）已进入 ER V5（`message` 表）、OpenAPI v1.3.0，仅覆盖主留言、单层回复、分页与按权限删除，不含审批、敏感词、点赞、附件或多级嵌套回复；1.3.4 在线预览已进入 OpenAPI v1.4.0，不新增数据库表，任务状态在 JVM 内存、PDF/Markdown 缓存与临时文件在磁盘目录。**D4 预研结论已由 1.3.4 正式集成**：`.docx/.pptx` 经 LibreOffice Headless 转 PDF 后由 `pdfjs-dist` 展示，`.md` 经 `markdown-it`+`DOMPurify` 安全渲染，`.doc/.ppt` 不在默认支持范围。按 [M2 本地收尾范围与验收口径](acceptance/M2-local-scope-decision.md)，本次不交付部署；部署镜像未内置 LibreOffice、Linux/Docker 运行未实测与正式验收签字仍保持未完成状态，不列为本地收尾阻塞。`V4` 已用于资源/公告共享迁移，`V5` 已用于留言板共享迁移，后续共享结构从 `V6` 起编号。

## 目录

```text
docs/
├── api/
│   ├── README.md          # 契约使用说明、实现状态、错误码、校验方式
│   ├── openapi-v1.yaml    # OpenAPI 3.0.3 契约 v1
│   └── CHANGELOG.md       # 契约变更记录（D3 初始、v1.1.0、1.3.3、M1 1.3.2、M2 v1.2.0 资源/公告、v1.3.0 留言板、v1.4.0 在线预览）
├── acceptance/
│   ├── D3-self-check.md   # D3 技术自检记录（非教师签字）
│   ├── M1-readiness-checklist.md  # 2026-12-26 M1 开工前逐项落实记录（非教师签字）
│   ├── M1-exam-grade-system-test.md # 1.3.3 系统测试、缺陷记录与残余风险
│   ├── M1-course-system-test.md     # 1.3.2 课程/选课与教师端冒烟测试记录
│   ├── M2-resource-announcement-system-test.md # 1.3.2 M2 资源/公告测试与断点续传冒烟
│   ├── M2-local-scope-decision.md # 2026-12-31 本地收尾范围与验收口径（不部署）
│   └── M2-online-preview-system-test.md # 1.3.4 在线预览自动化、真实转换、HTTP 端到端与浏览器走查记录
├── engineering/
│   ├── README.md          # 工程约定（B-01～B-07、C-01～C-05、D 组）
│   ├── cross-module-course-access.md  # B-05 课程访问最终接口与评审结论
│   └── resource-announcement-design.md # M2 资源/分片/公告设计、校验与 1.3.4 边界
├── database/
│   └── ER.md              # M1/M2 核心 ER 图与 24 张表说明（含 V4 资源/公告与 V5 课程留言）
├── research/
│   ├── D4-LibreOffice预览预研.md  # D4 真实转换证据、结论与 M2 集成建议
│   └── assets/d4/         # 5 张精选小型渲染证据图
└── README.md              # 本导航
```

## 文档约定

- 工程文档与代码同仓库、同评审、同版本管理；文档路径和标题保持稳定，链接使用相对路径（含空格路径使用尖括号或 URL 编码）。
- API 契约是前后端联调的唯一事实来源；接口、表结构变更先改契约或新增迁移脚本，再改代码与测试。接口变更须提前 1 天公告并同步更新契约、代码与测试；不直接修改已执行的 Flyway 脚本。
- 新增工程文档时请更新本索引；中文说明文档使用 UTF-8，表格前后保留空行。
- 不把真实密钥、`.env`、H2 数据文件、上传数据、构建产物或 IDE 配置写入文档或提交到仓库。
