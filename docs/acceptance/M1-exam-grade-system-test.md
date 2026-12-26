# 1.3.3 在线测验与成绩模块系统测试记录

> 日期：2026-12-26  
> 测试与部署负责人：朱家琦  
> 分支：`feat/1.3.3-online-exam-grades`（基线 `origin/main` `84abbd5`）  
> 范围：题库、组卷、在线测验、学员答卷、教师批改、成绩发布、学员成绩查询，以及配套部署脚本的静态校验  
> 结论：**本地自动化与静态验证通过**；真实 Docker/Linux 启动、HTTPS、备份恢复演练与浏览器端到端验收尚未执行，不能把本记录当作生产上线签字。

## 1. 测试环境与方法

- Windows 开发机，JDK 17 运行 Maven Wrapper，Node.js 20+ / npm，Git Bash 仅用于 Shell 语法检查，Docker CLI + Compose v5.6.0（**Docker daemon 未启动**）。
- 后端测试使用 Spring Boot `@SpringBootTest` + MockMvc + 事务回滚，测试 profile 使用独立内存 H2 `jdbc:h2:mem:spm_test`，不读写开发库 `data/spm.mv.db`。
- 前端验证使用真实 TypeScript 类型检查与 Vite 生产构建；页面全部调用真实后端 API，不使用假数据。
- OpenAPI 使用 Redocly CLI `2.94.0` 的 `minimal` 规则集；部署配置使用 `docker compose config --quiet` 合并不启动容器。

## 2. 自动化与静态检查结果

| 编号 | 检查项 | 命令/依据 | 结果 |
|:---|:---|:---|:---|
| T-01 | 后端全量测试 | `backend` 下 `.\mvnw.cmd -q test` | **38 / 38 通过**，0 failure、0 error、0 skipped；6 个测试类 |
| T-02 | 认证与既有回归 | `AuthFlowIntegrationTest` 19、`RegistrationIntegrationTest` 6 | 全部通过，既有认证/注册能力未回退 |
| T-03 | 基础设施与迁移 | `InfrastructureIntegrationTest` 5、`DatabaseConstraintIntegrationTest` 2、`ProductionMigrationIsolationTest` 1 | 全部通过；生产 profile 仅加载共享迁移 V1，不加载 dev V2/V3 |
| T-04 | 1.3.3 集成测试 | `ExamGradeFlowIntegrationTest` 5 | 全部通过，覆盖完整闭环、导入部分成功、越权、列表隔离、B-05 判定 |
| T-05 | 前端类型检查 | `frontend` 下 `npm run type-check` | 通过，退出码 0 |
| T-06 | 前端生产构建 | `frontend` 下 `npm run build` | 通过，1518 个模块完成转换并产出 `dist/` |
| T-07 | OpenAPI 校验 | `npx --yes @redocly/cli@2.94.0 lint --extends=minimal docs/api/openapi-v1.yaml` | valid，无 warning/error，退出码 0 |
| T-08 | Compose HTTP 配置 | 临时以 `.env.example` 生成被忽略的 `deploy/.env` 后 `docker compose -f deploy/docker-compose.yml --env-file deploy/.env config --quiet` | 合并成功，退出码 0；仅 `frontend`、`backend` 两个服务，无数据库容器 |
| T-09 | Compose HTTPS 覆盖 | 在 T-08 基础上追加 `-f deploy/docker-compose.https.yml` 执行 `config --quiet` | 合并成功，退出码 0；端口为 `80`、`443`，`SPM_DB_PATH=/var/lib/spm/data/spm`，`SPRING_PROFILES_ACTIVE=dev` |
| T-10 | 备份/恢复脚本语法 | Git Bash `bash -n deploy/backup.sh deploy/restore.sh` | 通过，退出码 0 |
| T-11 | 恢复脚本安全保护 | 不带 `CONFIRM_RESTORE=YES` 执行 `restore.sh`；再以不存在的归档执行 | 两次均按预期退出 1，分别提示需要确认与用法，不触碰数据目录 |

> T-08/T-09 的临时 `deploy/.env` 校验后已删除，未入库。`--env-file` 只影响变量插值，Compose 服务中的 `env_file: .env` 仍要求该文件先存在，因此首次部署必须先执行 `cp deploy/.env.example deploy/.env`。

## 3. 功能覆盖

| 能力 | 自动化/静态证据 | 状态 |
|:---|:---|:---|
| 题库新增、查询、编辑、归档 | `ExamGradeFlowIntegrationTest` 完整闭环：CRUD、选项校验、归档幂等；编辑/归档后历史试卷快照不变 | 通过 |
| `.xlsx` 批量导入 | 2 行样本中 1 行成功、1 行错误，返回 `PARTIAL`、成功/失败计数与第 3 行错误明细，仅有效行入库 | 通过 |
| 比例组卷与快照 | 2 题 30 分，`QUESTION_COUNT` 与 `SCORE` 双口径规则均 `satisfied=true` | 通过 |
| 测验生命周期 | `DRAFT → ACTIVE → CLOSED`；非法迁移返回 409；学员只能看到 `ACTIVE`；未在作答窗口返回业务错误 | 通过（接口级） |
| 学员开始/继续答题与交卷 | 只返回选项文本不泄露正确答案；选择题集合完全匹配才得分；简答题 `PENDING_REVIEW`；重复交卷返回同一 `submittedAt` | 通过 |
| 教师批改与改分留痕 | 简答题评分后转 `PENDING_PUBLISH`；对选择题人工给分 422 / 42201；发布前改分要求原因并写审计；审计日志 2 条 | 通过 |
| 成绩发布与学员查分 | 发布前 `/grades/me` 不返回记录；发布后返回总分 25/30；已发布后改分返回 409 / 40901；发布写审计日志 | 通过 |
| 角色与数据范围 | 未登录写接口 401；学员调用教师写接口 403；外团队教师 404；管理员全课程；学员/教师列表不泄露其他课程测验 | 通过 |
| 前端页面 | 学员 `/student/exams`、`/student/grades`；教师 `/teacher/exams`、`/teacher/grade-publish`、`/teacher/grades`；类型检查与构建通过 | 构建通过，未做浏览器 E2E |
| 部署静态配置 | Dockerfile 多阶段构建、Nginx `/api/` 代理与 SPA 回退、HTTP/HTTPS Compose、备份恢复脚本 | 静态校验通过，未实际启动 |

## 4. 缺陷记录

| 缺陷编号 | 严重级别 | 现象与影响 | 根因 | 修复与回归 | 状态 |
|:---|:---|:---|:---|:---|:---|
| DEF-133-001 | 高（数据范围泄露） | `GET /api/v1/exams` 不带 `courseId` 时，学员会看到其他已发布课程的 `ACTIVE` 测验；非教学团队教师也绕过了课程数据范围过滤 | `ExamService.listExams` 只对 `courseId == null && !student` 的教师做 `canTeach` 过滤，学生分支未调用 `CourseAccessService`；管理员判断也未统一 | 修复为：管理员全部可见；学员必须 `canAttempt`（已选且课程已发布）；教师必须 `canTeach`。新增 `ExamGradeFlowIntegrationTest.examListWithoutCourseIdOnlyShowsCoursesUserCanAccess`，验证学员/教师看不到其他课程测验、管理员可见；后端全量 38 个测试通过 | **已关闭（2026-12-26）** |
| OBS-133-001 | 部署注意 | 仅用 `--env-file deploy/.env.example` 执行 Compose 校验时提示 `deploy/.env not found` | Compose 的 `env_file: .env` 是服务级文件依赖，不会因命令行 `--env-file` 自动存在 | 已在部署手册把“先复制 `.env`”列为前置步骤，并在测试记录中说明；不修改生产配置的必需文件约束 | 已澄清 |
| OBS-133-002 | 预部署风险（已预防） | 后端容器以动态系统 UID 运行时，Linux 绑定挂载的宿主机目录可能因属主不匹配导致 H2 无法写文件 | 原始 Dockerfile 的 `useradd --system` 未固定 UID/GID，宿主机目录权限不可预期 | Dockerfile 固定 `spm` 用户 UID/GID `10001`；部署手册要求 `sudo chown -R 10001:10001 data/spm uploads`。因未启动 Docker，该修复仅静态确认，待真实 Linux 环境验证 | 已修复待实测 |

## 5. 未验证项与残余风险

1. **Docker 实际运行未验证**：开发机 Docker daemon 未启动，未执行镜像构建、`up`、健康检查、容器日志与卷写入验证；需在 Linux 预部署环境补测。
2. **HTTPS 未握手验证**：仓库无真实证书，`https.conf` 只做配置检查；证书路径、域名与 301/443 行为待部署后验证。
3. **备份/恢复未演练**：已验证脚本语法与恢复保护，但未用真实容器数据执行备份、删除恢复与重启后登录验证；M2 前需完成一次恢复演练并记录耗时与结果。
4. **浏览器端到端未执行**：前端通过类型检查、生产构建与后端接口集成测试；尚未用真实浏览器按学员/教师页面逐项点击并留存截图或自动化 E2E 记录。
5. **生产账号初始化缺口**：`prod` profile 不加载演示数据，目前没有正式教师/管理员初始化脚本；公网/正式环境启用前必须补齐。
6. **B-05 待评审**：`CourseAccessService` 为 1.3.3 初始实现，`courseTitle(Long)` 为成绩列表展示课程名的额外补充，需课程模块负责人确认；课程模块完整矩阵测试仍由 1.3.2 负责。

## 6. 结论与后续

- 本次 1.3.3 模块在本地自动化范围内达到提交评审条件：17 个接口按契约实现，完整业务闭环、幂等、越权、状态机、审计留痕、导入错误明细与列表数据范围均有测试证据。
- 系统测试发现的 `DEF-133-001` 已在合并前关闭，并加入回归测试，避免只修当前接口而遗漏无 `courseId` 的列表入口。
- 下一步：在 Linux 主机启动 Docker Compose 完成预部署验证；补浏览器端到端验收；由课程模块负责人评审 B-05 初始实现与 `courseTitle` 补充；最终由组长/课程负责人验收签字。
