# M1 开工前落实记录

> 记录日期：2026-12-26（Asia/Shanghai）  
> 对照来源：《SPM-8 M1 开工前待确认约定清单》（待确认草案，不是执行基线）  
> 记录性质：项目组工程落实与自测记录，**不是教师验收签字，也不是组会决议**。涉及分工、工时、产品口径的修订均以待追认稿进入评审，追认前已发布基线仍为启动会 v1.2、需求确认记录 v1.0。

## 一、结论

本轮把清单中**组内能够直接落地的阻断项与工程约定**落实到代码、契约、测试和成本工作簿：

- 后端新增公开学员自助注册 `POST /api/v1/auth/register`，Mapper 与 SpringDoc 扫描放开到全应用/全控制器，三处锁死“只有骨架”的测试改为可增长基线，新增 6 个注册集成测试；全量 **33 个测试通过**。
- 前端路由与侧栏菜单拆分为学员/教师/管理员角色模块，待实现菜单如实标记为 `pending-m1` 且不可点击，不注册假路由、不展示假数据；`type-check` 与生产构建通过。
- OpenAPI v1.1.0 修订稿纳入注册与范围/权限口径，Redocly 校验通过；启动会 v1.3、需求确认 v1.1、成本工作簿 v1.3、工程约定与跨模块提案已更新或新增。
- **M1 核心业务接口（课程、题库、组卷、测验、批改、成绩等 27 个操作）仍待 M1 实现；前端注册页面尚未开发。** 教师/组会尚未确认的事项集中列在第五节，不冒充已关闭。

## 二、阻断项 B-01～B-07 落实结果

| 编号 | 事项 | 本轮落实情况 | 状态 |
|:---|:---|:---|:---|
| ★B-01 | 注册及用户账户接口未进 OpenAPI | 新增 `POST /api/v1/auth/register`：公开、固定 `STUDENT`、不自动登录；请求 `username/password/displayName`。用户名以字母开头、4–32 位字母/数字/下划线（保存统一小写）；密码 8–64 位可见 ASCII、至少含一个字母和一个数字、不允许空白；展示名去首尾空白后 1–100 字符。BCrypt 入库，`sys_user` 与 `sys_user_role` 同事务写入，审计操作人回填为新用户本人；忽略请求中的 `role/roles/enabled/id/passwordHash` 等字段。用户名重复（忽略大小写）返回 409 / 40901 且不覆盖原账号；成功返回 201 与 `id/username/displayName/roles`，不含令牌、密码或哈希。教师/管理员账号仍由初始化数据或管理员运维创建。已同步 OpenAPI、CHANGELOG、API/后端/根 README，并新增 6 个集成测试。 | **技术设计与实现已完成**；密码/展示名规则待教师与产品追认 |
| ★B-02 | 两处全局扫描停留在 D3 认证范围 | `SpmApplication` 改为 `@MapperScan(basePackages = "com.spm", annotationClass = Mapper.class)`，新模块的 `@Mapper` 接口自动注册；`springdoc.packages-to-scan` 改为 `com.spm`、`paths-to-match` 为 `/api/**`，运行文档展示所有已实现控制器。运行时 OpenAPI 测试校验已实现路径与契约 `x-implementation-status: implemented` 对齐，并以 `@Hidden` 排除测试支持控制器。 | 已完成 |
| ★B-03 | 三处测试锁死骨架状态 | `DatabaseConstraintIntegrationTest` 改为断言基线 19 张业务表存在且不出现期末/预警/加权表，保留 CHECK 约束验证；`InfrastructureIntegrationTest` 按契约 `implemented` 路径集校验运行时文档（当前含注册共 4 个操作），不再断言课程等路径不存在；`ProductionMigrationIsolationTest` 校验仅共享迁移位置执行、`sys_user=0`、角色字典 3 条、基线业务表存在，不再锁死迁移版本号。 | 已完成 |
| ★B-04 | 前端业务路由和菜单未分文件 | 新增 `frontend/src/router/modules/{types,index,public,student,teacher,admin}.ts`，各角色模块声明 `id/owner/role/routes/menu`；`src/config/menu.ts` 的 `getRoleMenu` 按 `order` 生成菜单；`WorkbenchLayout.vue` 从 `roleRouteModules`/`getRoleMenu` 渲染，不再手工维护角色菜单。待实现菜单统一 `status: 'pending-m1'`，仅展示“待实现”且不可点击。 | **代码已完成**；共享外壳维护人暂按王浩天登记，待组会确认 |
| ★B-05 | 1.3.2 与 1.3.3 跨模块接口 | 新增 `docs/engineering/cross-module-course-access.md`，提案 `com.spm.course.service.CourseAccessService` 的“可管理/可查看/可作答”只读校验语义及 403/404 口径；OpenAPI 统一为“角色入口不符或可见资源权限不足 403，资源不存在或数据范围不可见 404”。1.3.3 不直接查 `course*` 表。 | **提案已提交**；接口本身待黄琦铮、朱家琦评审确认后在业务 PR 落地 |
| ★B-06 | R11 核减未落地 | 启动会 v1.3、需求确认 v1.1、`week2/README.md` 与成本工作簿 v1.3 已同步：`1.2.5.1` 改名为“小测成绩核定与发布”（5 人时），`1.2.5.2` 改名为“小测成绩查询与核对”（4 人时），合计 17→9、核减 8 人时且不置换新功能；朱家琦直接工时 69→61；分工工时 朱文清 66 / 王浩天 61 / 黄琦铮 68 / 朱家琦 61，合计 256 人时、7,680 元；成本基准 308 人时 / 9,240 元，管理储备 4 人时 / 120 元，计划总预算 312 人时 / 9,360 元，可用 320、余量 64；W3 直接 70→62；挣值 PV 重算为 W1 2,400、W2 4,800、W3 6,960、W4 9,240 元，AC/EV 留空由实际填写。明确 **M1 现场验收包含学员自助注册**；历史周报 PDF/DOCX 不改写。 | **修订稿已完成**；待组会追认 |
| ★B-07 | 管理员课程管理范围未定义 | OpenAPI 顶部角色约定、操作描述与工程约定统一为：`ADMIN` 可查看和管理全部课程及其题库、试卷、测验与成绩，不设“被授权管理员”表/字段；教师仅限所授课程（负责人级操作另有约束），学员仅见已发布课程与本人数据。需求确认 v1.1、启动会 v1.3 同步记录。 | **文档口径已统一**；组内口径待组会追认，权限实现随 M1 业务接口落地 |

## 三、产品口径（C / Q）与工程约定（D）

### 3.1 C-01～C-05 / Q-01～Q-05

以下仍由朱文清向教师确认后回填，**本轮未替代教师签字、未新增已确认结论**：

| 编号 | 仍待确认 | 当前执行边界 |
|:---|:---|:---|
| C-01 / Q-01 | Word/PPT 是否覆盖旧 `.doc`/`.ppt`、文件大小上限、预览白名单 | 预览属 M2；不取消 R04 的 Word/PPT/Markdown 任一类；D4 已实测 `.docx/.pptx` 可行、旧格式仅部分支持 |
| C-02 / Q-02 | 选择题细分类型、是否补考/多次作答、时长是否强制与超时处理 | 按单选/多选（`choiceMode: SINGLE/MULTIPLE`），无判断题；每生每试一份答卷；`durationMinutes` 仅存时长 |
| C-03 / Q-03 | 组卷比例按题量还是分值、具体比例 | 契约同时支持 `QUESTION_COUNT` 与 `SCORE`，同口径比例和为 1.0000，同时给出必须同时满足；具体比例由教师组卷时配置 |
| C-04 / Q-04 | 导入模板列名/必填字段、简答题评分标准与分数精度 | `.xlsx`、≤5 MB、逐行校验返回错误行；分数最多两位小数、范围 `[0, 该题满分]`；模板列定义待 Q-04 回填后冻结 |
| C-05 / Q-05 | 小测成绩是否需要汇总、统计、导出或外部成绩导入 | 当前契约只有教师确认发布与查询，不含统计/导出/导入；若需要走 M2 新增契约，不临时塞进 M1 |

尚未写入需求确认记录的契约默认规则（选择整题全对得分否则 0 分、每生每试一份答卷、超时处理、管理员全课程）仍需教师或产品/组会追认，未确认前按现有契约实现，不扩展功能。

### 3.2 D 类工程约定

已落为组内执行约定，见 [工程约定与 M1 开工前落实](../engineering/README.md)（修订稿，待组会通过），覆盖：

| 主题 | 落地口径 |
|:---|:---|
| 表归属 | 1.3.1 / 1.3.2 / 1.3.3 各自只写自己的表；跨模块只读走 Service，不直接写对方表、不跨模块 JOIN 后回写 |
| 迁移规则 | `V1__init.sql`、`db/dev/V2__dev_seed.sql` 已执行不得修改；新迁移从 `V3` 起由王浩天统一分配版本号，避免撞号；仍用 H2 2.x，不引入 MySQL/Redis/MQ |
| 公共代码归属 | `SpmApplication`、`application.yml`、`SecurityConfig`、`OpenApiConfig`、`GlobalExceptionHandler`、`ErrorCode`、`MybatisPlusConfig` 等公共文件由王浩天维护，其他人提 PR/issue，不并行直改 |
| 错误码 | 统一响应 `ApiResponse{code,message,data}`；优先复用通用码 40001/40002/40101/40301/40401/40501/40901/41501/42201/50001；新增业务码先改 `ErrorCode`、OpenAPI 与测试；注册已使用 40901 |
| 审计与操作人 | `created_by/updated_by` 从 `UserPrincipal.id` 取当前登录用户，绝不信前端传入；注册操作人回填为新用户本人；改分/发布等审计与状态变更同事务留痕 |
| 本地数据库隔离 | 每人用 `SPM_DB_PATH` 指向自己的 H2 文件，不共用 `data/spm.mv.db`，同一文件只能一个后端进程打开；自动化测试用独立内存库 `spm_test` |
| 样例数据 | 现有 dev/test 种子仅 3 个演示账号；以后演示课程/题目/试卷/测验/成绩样例走新增 dev 迁移（V3+，仅 `db/dev`）或测试夹具，不改 V2；联调 mock 统一从 OpenAPI 生成，不各写一份假数据 |
| 前端接口层 | 每个业务域一个 `src/api/<domain>.ts` 与 `src/types/<domain>.ts`，统一 `request<T>`、`ApiError`、`getErrorMessage`；复用 Element Plus 与 `ErrorState`；合并后不用假数据 |
| 事务与幂等 | 单模块写操作一个 `@Transactional`；跨模块校验只读；提交答卷/成绩发布按唯一约束 + 事务 + 幂等返回，不只靠前端校验 |
| 测试最低要求 | 新接口覆盖正常路径、401、无权限 403、数据归属越权、关键业务规则；后端用 `@ActiveProfiles("test")` + `@Transactional` 或唯一用户名；前端暂无单测框架，以 `type-check`/`build` 为准，是否引入 Vitest 另定 |
| 接口变更与合并 | 分支 `feat/<WBS>-<desc>`，提交信息带编号；契约先行并同步 CHANGELOG/README/代码/测试；合并前至少 1 人评审，`main` 始终可构建 |
| 文档版本 | 实质修订改版本号并写日期、修订人、变更与影响；历史归档不改。本轮启动会 v1.3、需求 v1.1、成本表 v1.3 为待追认修订稿 |

## 四、验证记录

检查时间：2026-12-26 13:03（Asia/Shanghai），在仓库根目录对应子目录执行；本轮最终状态实际运行结果如下。

### 4.1 后端自动化测试

```powershell
cd backend
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
.\mvnw.cmd test
```

结果：**BUILD SUCCESS，Tests run: 33, Failures: 0, Errors: 0, Skipped: 0**（Maven 总耗时 33.186 s）。

| 测试类 | 用例数 | 失败/错误/跳过 | 本轮覆盖 |
|:---|---:|:---:|:---|
| `AuthFlowIntegrationTest` | 19 | 0 / 0 / 0 | D3 既有登录、`/me`、401/403、管理员探针、统一错误响应等回归 |
| `RegistrationIntegrationTest` | 6 | 0 / 0 / 0 | 注册成功（201、小写用户名、BCrypt、审计回填、唯一 STUDENT、无 token/密码/哈希，随后可登录）；伪造 `role/roles/enabled/id/passwordHash` 不提权；忽略大小写重名 409/40901 且不覆盖原密码；非法用户名/密码/展示名统一 400/40001 且不落库；坏 JSON 400/40002、错误 Content-Type 415/41501；用户名 4/32 边界与展示名去空白 |
| `DatabaseConstraintIntegrationTest` | 2 | 0 / 0 / 0 | 基线表存在且无越界成绩表；简答题禁止自动评分、成绩发布字段与状态约束 |
| `InfrastructureIntegrationTest` | 5 | 0 / 0 / 0 | 测试库内存 H2、Flyway、健康检查、运行时 OpenAPI 与契约已实现集一致、Swagger UI 可达 |
| `ProductionMigrationIsolationTest` | 1 | 0 / 0 / 0 | 仅共享迁移执行、`sys_user=0`、角色字典 3、基线表存在 |

日志中的 `IllegalStateException: SQL syntax error: SELECT password_hash FROM sys_user` 由 `@Hidden` 测试控制器故意抛出，用于验证 500 响应不泄露 SQL/堆栈，不是失败或缺陷。注册测试走 MockMvc + 独立内存 H2，不写开发库，也未做真实浏览器端到端提交。

### 4.2 前端检查与构建

```powershell
cd frontend
npm run type-check
npm run build
```

- `npm run type-check`（`vue-tsc --noEmit`）退出码 0。
- `npm run build` 退出码 0：Vite 6.4.6 转换 1506 个模块，约 10.11 s 生成 `frontend/dist/`（构建产物不入库）。

本机前端无自动化浏览器/E2E 测试框架，本轮未新增 Vitest；角色模块、菜单生成与 `WorkbenchLayout` 渲染逻辑经代码核对，编译通过，不表述为已完成浏览器交互验收。

### 4.3 OpenAPI 契约校验

```powershell
npx --yes @redocly/cli@2.94.0 lint --extends=minimal docs/api/openapi-v1.yaml
```

结果：`Your API description is valid.`（validated in 364ms）。契约共 31 个操作：4 个已实现（注册、登录、当前用户、管理员权限探针），27 个 M1 待实现（课程/资源线 10、测试与成绩线 17）。运行时默认文档按已实现控制器展示，不把 27 个待实现操作标成可用。

### 4.4 成本工作簿校验

已用 openpyxl 读取修订后的工作簿 4 个工作表并核对：成本估算 26 个工作包/256 人时/7,680 元；成本预算 308 人时/9,240 元、管理储备 4 人时/120 元、计划总预算 312 人时/9,360 元；挣值跟踪 BAC 9,240 元、PV 累计 2,400/4,800/6,960/9,240 元，AC/EV 为空白实际填写区；WBS 中小测成绩两项已改名且工时合计 9 人时。未改动历史周报 PDF/DOCX。

## 五、仍未关闭与评审入口

1. **组会追认**：启动会 v1.3、需求确认 v1.1、成本工作簿 v1.3、工程约定执行稿、共享外壳维护人（建议王浩天）、管理员全课程口径，均待组会追认/确认后才成为正式决议；追认前执行基线仍是 `main` 上 v1.2/v1.0。
2. **教师/产品确认**：C-01～C-05 / Q-01～Q-05，以及注册密码/展示名规则、选择题整题全对得分、每生每试一份答卷、超时处理等契约默认规则。
3. **跨模块接口**：`CourseAccessService` 仅提案，待黄琦铮、朱家琦评审后在 1.3.2 业务 PR 实现并由 1.3.3 调用。
4. **M1 功能尚未实现**：27 个待实现操作及对应前端页面；前端注册页面待账户任务接入；M1 核心业务验收不在本次范围内完成。
5. **评审与合并**：本分支 `feat/spm8-m1-readiness` 的变更提交 PR 后至少 1 人评审；实际投入人时由各成员按台账补充，本记录不虚构已发生的工时或挣值。

## 六、相关文档

- [OpenAPI v1.1.0 修订稿](../api/openapi-v1.yaml) 与 [CHANGELOG](../api/CHANGELOG.md)
- [工程约定](../engineering/README.md) 与 [跨模块课程访问接口提案](../engineering/cross-module-course-access.md)
- [启动会纪要 v1.3 修订稿](<../../deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)、[需求确认记录 v1.1 修订稿](<../../deliverables/SPM-8/requirements/SPM-8 需求确认记录.md>)、[第二周成本修订说明](../../deliverables/SPM-8/week2/README.md)
- [项目总览](../../README.md)、[后端说明](../../backend/README.md)、[前端说明](../../frontend/README.md)、[D3 历史自检记录](D3-self-check.md)
