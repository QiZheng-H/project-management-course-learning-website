# 工程文档导航

本目录存放研发阶段的技术文档与工程约定。**课程过程交付物**（周报、会议纪要、成本表等）仍按原约定归档在 [`deliverables/`](../deliverables/SPM-8/kickoff/README.md)，不移动、不重复存放。

## 文档索引（D3 自检与 D4 实测后）

| 文档 | 状态 | 位置／说明 |
|:---|:---|:---|
| 需求确认记录（R04、R05、R10、R11） | **已确认（2026-12-17）** | [SPM-8 需求确认记录.md](../deliverables/SPM-8/requirements/SPM-8%20需求确认记录.md)；独立需求基线，覆盖早期周报的“待定”表述 |
| 项目启动会纪要暨技术路线决议 v1.2 | 已发布（执行基线） | [SPM-8 项目启动会纪要暨技术路线决议.md](../deliverables/SPM-8/kickoff/SPM-8%20项目启动会纪要暨技术路线决议.md)；数据库为 H2 2.x 嵌入式文件数据库 |
| API 契约 v1 | **已产出并通过基本校验（D3）** | [openapi-v1.yaml](api/openapi-v1.yaml)｜[API 说明](api/README.md)｜[变更记录](api/CHANGELOG.md)。30 个操作：3 个已实现、27 个 M1 待实现 |
| E-R 图与数据库设计 | **已产出并经 H2/Flyway 验证（D3）** | [database/ER.md](database/ER.md)：Mermaid ER 图、19 张业务表、状态机、比例/快照/导入说明、迁移边界 |
| 数据库迁移脚本 | **已落地（D3）** | `backend/src/main/resources/db/migration/V1__init.sql`（共享结构）；`backend/src/main/resources/db/dev/V2__dev_seed.sql`（仅 dev/test 演示账号） |
| 部署与运维说明 | 本地环境模板已提供；完整容器化待 W3 | [`deploy/README.md`](../deploy/README.md)、[`.env.example`](../deploy/.env.example)。当前无 Docker Compose/Nginx/Dockerfile/备份脚本，本地开发无需 Docker |
| 前端开发说明 | **骨架已初始化（D3）** | [`frontend/README.md`](../frontend/README.md)：登录、三角色工作台、403/404、Pinia、Axios、角色路由 |
| 后端开发说明 | **骨架已初始化（D3）** | [`backend/README.md`](../backend/README.md)：H2、Flyway、统一响应/异常、JWT/BCrypt、方法级权限、SpringDoc、Actuator、测试 |
| 运行状态与演示账号 | 已更新（D3） | [根 README 快速开始](../README.md#快速开始)：H2 文件位置、启动/验证命令、演示账号、常见问题 |
| D3 技术自检记录 | **已实测通过（2026-12-17）** | [D3-self-check.md](acceptance/D3-self-check.md)：27 个后端测试、前端类型检查与构建、临时 H2 文件真实登录纵切、重启持久化、401/403、运行时仅 3 个认证路径、忽略规则；**技术自检，不是教师验收签字** |
| D4 资源预览技术预研 | **已完成真实转换与渲染（2026-12-17，Windows 本机；Linux/Docker 未验证）** | [D4-LibreOffice预览预研.md](research/D4-LibreOffice预览预研.md)：LibreOffice 26.2.4.2；`.docx/.pptx` 实测支持静态只读 PDF，`.doc/.ppt` 仅 LO 往返样例且部分支持，Markdown 路线确认未实现；结论、失败形态、性能、部署与集成建议 |
| D4 复现脚本与样例 | **已落盘（小型合成样例）** | [`tools/preview-spike/`](../tools/preview-spike/README.md)：样例生成器、真实转换/失败/并发/超时清理脚本、小样例；安装包、PDF、日志等不计入交付 |
| 测试与验收记录 | D3 技术自检见上；课程历史归档沿用周报目录 | `deliverables/SPM-8/week<N>/`（本轮不改动课程文档）；`deliverables/SPM-8/requirements/` 的既有教师确认内容未被预研报告改写 |

## 事实来源与实现状态

- 需求与验收以《SPM-8 需求确认记录》和启动会决议 v1.2 为准：成绩只做在线小测验，不做期末成绩与预警；题型只有选择题与简答题，选择题自动评分、简答题只能教师人工批改，成绩须经教师确认发布后学员才可查询；题库需批量导入、组卷有比例约束、组卷后固化快照。
- 数据库统一采用 **H2 2.x 嵌入式文件模式**：dev 文件落在仓库根 `data/`，无数据库端口、无外部数据库服务/容器；测试用独立内存 H2。迁移脚本只用 H2 与 Flyway 支持的标准 SQL。**不得恢复 MySQL 或其它外部数据库依赖。**
- D3 运行代码只实现健康检查与认证纵切（登录、`/auth/me`、管理员方法级权限探针）。契约中的 **M1 待实现**接口尚未编码，运行时 Swagger 不会展示它们；前端工作台不展示假业务数据。
- 资源上传、文件转换、LibreOffice、在线预览属于 R04/M2，不进入本版 ER 表结构或 OpenAPI；未来迁移因 `V2` 保留给 dev 种子，从 `V3` 起编号。**D4 只完成预研**：报告中的扩展名结论、错误码与集成约束是 M2 设计输入，不代表预览接口或页面已实现；现有 D3 运行代码/契约未因预研改动。

## 目录

```text
docs/
├── api/
│   ├── README.md          # 契约使用说明、实现状态、错误码、校验方式
│   ├── openapi-v1.yaml    # OpenAPI 3.0.3 契约 v1
│   └── CHANGELOG.md       # 契约变更记录（D3 初始版本）
├── acceptance/
│   └── D3-self-check.md   # D3 技术自检记录（非教师签字）
├── database/
│   └── ER.md              # M1 核心 ER 图与 19 张表说明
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
