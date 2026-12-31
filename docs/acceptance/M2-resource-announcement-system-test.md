# M2 课程资源与公告系统测试记录（黄琦铮部分）

> 记录日期：2026-12-27（Asia/Shanghai）  
> 工作分支：`feat/1.3.2-m2-resources-announcements`（从 PR #8 的 `a9ca7e2` 新建，未改 `main`、未 push）  
> 记录性质：开发自测与接口/浏览器联调记录，**不是教师验收签字，也不是全组 M2 验收**。

## 一、范围与结论

按分工与用户确认的“只做黄琦铮的 M2”完成 1.3.2 资源/公告后端与教师端管理：

- **后端**：在 M1 31 个接口之上新增 18 个 M2 接口——课程资源 12 个（策略、列表、直接上传、详情、更新、删除、下载、分片初始化/状态/分片/完成/取消）与课程公告 6 个（列表、创建、详情、更新、删除、置顶）；新增共享迁移 V4（4 张表）。
- **教师前端**：新增 `/teacher/resources` 与 `/teacher/announcements` 两个真实接口页面。资源页包含浏览器 SHA-256、分片上传、断网/重选文件续传、秒传、元数据编辑、发布/撤回、删除、受保护下载；公告页包含草稿、编辑、发布/撤回、置顶/取消置顶、归档与删除。
- **不做**：学员资源区/公告栏页面、文件转换/在线预览（1.3.4，王浩天）、留言板（1.1.6）、管理员页面与前端注册页。下载原文件**不等于** R04 在线预览验收完成。

本地验证结论：**后端 54/54 测试通过；前端 type-check/build 通过（1534 模块）；OpenAPI v1.2.0 49 个操作全部 `implemented`；Redocly valid；真实 Chrome 完成“分片上传中模拟断网→断点续传完成→发布→下载字节一致→公告草稿置顶发布→student01 API 可见”。**

## 二、交付与接口核对

### 2.1 资源接口（12）

| 接口 | 验收点 | 自动化/冒烟 |
|:---|:---|:---|
| `GET /resources/policy` | 任意已登录角色读允许扩展名、文件上限、chunkSize；默认 `.docx/.pptx/.md`、50 MiB、5 MiB；测试用配置可覆盖 | `ResourceM2IntegrationTest.directUpload…` |
| `GET /resources?courseId=` | courseId 必填；教师/ADMIN 全状态、学员强制 PUBLISHED；keyword/status/分页；外团队/未选学员 404 | 资源列表/分页测试；直传生命周期测试 |
| `POST /resources` | MULTIPART 直传；创建 DRAFT；大小/类型/内容失败 422；无令牌 401、学员 403、外团队 404 | `directUploadEnforcesWhiteList…` |
| `GET /resources/{resourceId}` | 教师/ADMIN 全状态；学员只在已选且 PUBLISHED 课程看 PUBLISHED 资源 | `directUploadListDownloadVisibility…` |
| `PUT /resources/{resourceId}` | 标题/描述/状态全量更新；普通团队成员可编辑，外团队 404、学员 403 | 同一测试 |
| `DELETE /resources/{resourceId}` | 删除元数据并清理最后一个引用的 blob；另一共享资源继续可下载 | `deletingOneOfTwoResourcesSharingBlob…` |
| `GET /resources/{resourceId}/download` | JWT + 可见性后返回正确字节、MIME、attachment 文件名；无令牌 401；不可见 404；不泄露物理路径 | 直传生命周期测试；UI 下载验证 |
| `POST /resource-uploads` | 文件/课程/标题/指纹校验；同上传人相同指纹复用 UPLOADING 会话返回已有分片；同内容 blob 可用时秒传新建 DRAFT | `chunkUploadResumes…` |
| `GET /resource-uploads/{uploadId}` | 上传人或 ADMIN；返回 uploadedParts/uploadedBytes/chunkSize/totalParts/status | 续传测试；非 owner 404/学员 403 |
| `PUT /resource-uploads/{uploadId}/parts/{partNumber}` | 1..totalParts；分片字节数精确；重复同号幂等覆盖；返回最新分片列表 | 续传测试（错长度 400、正常 200） |
| `POST /resource-uploads/{uploadId}/complete` | 所有片齐全→大小/整体 SHA-256/内容校验→写 blob + 资源 DRAFT；缺片、篡改 422 无残缺资源；重复 complete 幂等 | `chunkUploadResumes…`、`chunkUploadRejectsTampering…` |
| `DELETE /resource-uploads/{uploadId}` | 仅取消 UPLOADING、清分片；重复取消幂等；取消后分片/完成 409；COMPLETED 取消 409 | `chunkUploadRejectsTampering…` |

### 2.2 公告接口（6）

| 接口 | 验收点 |
|:---|:---|
| `GET /announcements?courseId=` | 教师/ADMIN 可按 status 看全部；学员强制仅 PUBLISHED；pinned 优先，其后发布/更新时间/id 倒序；分页；外团队 404 |
| `POST /announcements` | 团队教师或 ADMIN；status 省略默认 DRAFT、pinned 省略默认 false；直接 PUBLISHED 写 publishedAt；标题/内容/枚举校验 400 |
| `GET /announcements/{announcementId}` | 教师全状态；学员只见已选且 PUBLISHED 课程的 PUBLISHED 公告，草稿/归档 404 |
| `PUT /announcements/{announcementId}` | 全量标题/内容/status/pinned；保持 PUBLISHED 不刷新 publishedAt；归档/草稿清空；再次发布写新时间；权限同创建 |
| `DELETE /announcements/{announcementId}` | 团队教师或 ADMIN 物理删除；不存在/外团队 404；学员 403 |
| `PATCH /announcements/{announcementId}/pin` | 只改 pinned/updatedAt；不改 publishedAt/status；草稿置顶学员仍不可见、发布后才排首位；null 400 |

### 2.3 数据、存储与权限约定

- **V4 迁移**：`resource`、`resource_upload_session`、`resource_upload_part`、`announcement`（含 FK/CHECK/索引）；M1 的 V1/V2/V3 未改。默认测试最终版本 `4`；生产共享迁移为 V1、V4，不加载 V2/V3 演示种子。后续共享迁移从 V5 起。
- **内容寻址存储**：`SPM_STORAGE_ROOT/blobs/<sha 前2位>/<sha256>` 存文件本体，DB 只存相对 `storage_key` 和元数据；分片在 `uploads/<uploadId>/<n>.part`，完成后清理；`tmp/` 做原子写入临时文件。下载始终经后端鉴权，不在 Nginx 静态目录。
- **内容门禁**：默认扩展名 `.docx/.pptx/.md`（Q-01 未确认，工程默认、可配置）；单文件默认 50 MiB、分片默认 5 MiB；OOXML 校验 ZIP 可读、`[Content_Types].xml` + `word/document.xml`/`ppt/presentation.xml`、解压上限/条目/压缩比；Markdown 校验 UTF-8 与 NUL；零字节、伪装/损坏文件返回 422 且不落元数据。原文件名去路径/控制字符后仅用于展示与 Content-Disposition，内部路径不用原文件名。
- **权限**：资源/公告写操作及上传会话使用 `canTeach`（本课程教学团队任一角色或 ADMIN）；课程元数据/团队仍维持原 `LEAD_TEACHER` 负责人口径。学员仅 PUBLISHED 读；课程不在 PUBLISHED 或未选课时学员对资源/公告 404；外团队 404；角色入口不符 403。上传会话仅 uploader 或 ADMIN 可读/操作。
- **事务与幂等**：分片/会话/资源写入单事务；upload part 同编号可重试覆盖，complete 重复幂等，取消重复幂等；缺失/尺寸错误的分片不计入 uploadedParts；完整 SHA-256 与合并后内容校验在创建资源前。删除资源时只有无其它引用才删 blob；共享 blob 场景有回归。
- **公告时态**：`publishedAt` 仅 PUBLISHED 有值且由服务端写；数据库 CHECK `ck_announcement_published` 防止不一致；`pinned` 仅排序；删除为物理删除，无回收站。

## 三、实际验证记录

### 3.1 后端全量

环境：macOS arm64；无独立 JDK 17，使用 IDEA 内置 JBR `21.0.8`（Maven `release=17`）；Maven `3.9.6`；本地仓库隔离到工作区 `.cache`。

```bash
cd backend
JAVA_HOME='<IntelliJ JBR 21>' \
  '<maven-3.9.6>/bin/mvn' -q -Dmaven.repo.local='<workspace>/.cache/m2/repository' test
```

结果：

| 测试类 | 用例数 | 结果 |
|:---|---:|:---|
| `AuthFlowIntegrationTest` | 19 | 0 failure / 0 error |
| `RegistrationIntegrationTest` | 6 | 0 failure / 0 error |
| `CourseFlowIntegrationTest` | 7 | 0 failure / 0 error |
| `ExamGradeFlowIntegrationTest` | 5 | 0 failure / 0 error |
| `InfrastructureIntegrationTest` | 5 | 0 failure / 0 error（运行时 OpenAPI 路径=契约 49 个） |
| `DatabaseConstraintIntegrationTest` | 2 | 0 failure / 0 error（23 表含 V4 与 CHECK） |
| `ProductionMigrationIsolationTest` | 1 | 0 failure / 0 error |
| **`ResourceM2IntegrationTest`（新增）** | **6** | 0 failure / 0 error |
| **`AnnouncementM2IntegrationTest`（新增）** | **3** | 0 failure / 0 error |
| **合计** | **54** | **0 failure / 0 error / 0 skipped** |

新资源用例覆盖：直接上传生命周期与角色/可见性/下载字节/删除；白名单、空文件、坏 UTF-8、伪装/缺部件 OOXML、超限、合法 docx/pptx；分片 init 幂等续传、缺片/错长度、上传顺序、整体 SHA-256、秒传、重复 complete；篡改分片 422、取消/幂等/状态冲突、上传人隔离；共享 blob 引用删除；分页/关键字/状态/权限。新公告用例覆盖：草稿→发布→归档→再发布、publishedAt 保持/清空/重写、pinned 排序与草稿隐藏、删除、状态/字段校验、团队/外团队/学员/管理员权限、课程 DRAFT 后学员 404、DB CHECK。

### 3.2 前端静检与构建

环境：Node `v24.15.0`，npm `11.12.1`；依赖按 lock 安装。

```bash
cd frontend
npm run type-check   # vue-tsc --noEmit，退出码 0
npm run build        # 1534 modules transformed；退出码 0
```

### 3.3 OpenAPI 校验

```bash
npm exec --yes --cache .cache/npm --package=@redocly/cli@2.94.0 -- \
  redocly lint docs/api/openapi-v1.yaml --extends=minimal
```

结果：`Your API description is valid.`，无 warning/error。`info.version=1.2.0`，共 35 个 Path Item、49 个 Operation 全部 `implemented`。编写中曾出现 `/resources/{resourceId}/download` 与 `/resources/uploads/{uploadId}` 的 ambiguous-path warning，已将分片会话独立为 `/api/v1/resource-uploads`，复测无 warning。运行时路径由 `InfrastructureIntegrationTest` 对照 `x-implementation-status` 验证。

### 3.4 真实浏览器冒烟（Chrome Headless + Playwright Core）

独立隔离环境：后端在端口 `18080`、独立 H2 文件 `SPM_DB_PATH=.tmp/spm-m2-smoke`、独立资源根 `SPM_STORAGE_ROOT=.tmp/spm-m2-files`；为验证多片把 `SPM_STORAGE_CHUNK_SIZE_BYTES=16384`；Vite `5173` 代理到 18080。使用 48031 字节合法 Markdown 文件（3 片），由真实 Chrome 登录 `teacher01`：

1. 教师工作台显示能力 `5 / 5 已开放`，点击“资源管理”进入 `/teacher/resources`；页面读取到服务端策略：`.docx / .md / .pptx`、50 MiB、分片 16 KiB。
2. 通过“上传资源”选择 3 片 Markdown、填写标题/描述；浏览器计算 SHA-256 后开始上传。用 Playwright 在第一次请求第 2 片时主动 `route.abort('failed')`，页面显示“上传已中断，可继续断点续传”、进度 **34%**、重试按钮“继续上传（断点续传）”，并已上传 16.0 KiB。
3. 点击“继续上传”：重新 init 返回同一 UPLOADING 会话和已有第 1 片；只补第 2/3 片，整体校验通过并完成，页面显示资源编号；资源初始为草稿。这验证了真正的断点续传（不是重新从第 1 片开始）。
4. 在资源表格点击“发布”，状态变为已发布；点击“下载”，Playwright 捕获下载文件名为 `m2-resume.md`，保存后与源文件字节完全相同。
5. 进入 `/teacher/announcements`，新建公告草稿（默认 DRAFT），列表显示；点击星标置顶，点击发布；列表显示置顶 + 已发布；页面无其他 console error（唯一预期错误是第 2 步主动 abort 产生的 `net::ERR_FAILED`）。
6. 以 `student01` 调用真实 API：`GET /resources?courseId=<SPM-DEMO>` 可见刚发布的资源；`GET /announcements?courseId=<SPM-DEMO>` 可见已发布且 pinned 的公告，并在第一条。

冒烟只覆盖上述 happy path 与一层断网；导入 `.xlsx`/直传/所有错误分支/更换文件/公告编辑弹窗/多角色页面仍由后端集成测试与前端 type-check 覆盖，未宣称完整浏览器 E2E。

### 3.5 仓库/迁移

- 只新增 `V4__resources_and_announcements.sql`；未修改 V1/V2/V3。`DatabaseConstraintIntegrationTest` 与 `ProductionMigrationIsolationTest` 在新版本下全绿。
- 不提交 `.env`、H2 文件、`uploads/`、`node_modules`、`dist/`、`.cache/`、Playwright 临时脚本；临时 H2/上传根在 `.tmp/` 且已被忽略。实际工时未在此伪造，由本人在共享台账按 WBS 记实。

## 四、明确待确认与未完成边界

1. **Q-01 未获教师回填**：本实现按 D4 建议采用 `.docx/.pptx/.md` 默认白名单、50 MiB 上限、5 MiB 分片，均可通过环境配置调整；旧 `.doc/.ppt` 未纳入默认值，未将工程默认伪装成教师确认。未提供/未宣称 Word、PPT、Markdown 在线预览；它属于 1.3.4 王浩天，当前仅有上传与下载（R04 的最终验收仍必须完成预览，下载不能替代）。
2. **全组 M2 未完成**：学员资源区页面、学员公告栏页面、留言板、管理员页面、前端注册页与文件转换未做；公告栏页面主责朱文清、资源区及资源页面王浩天；不得把本次 49 个后端接口宣称为 26 个工作包全部完成。
3. **未提供文件替换接口**：本轮“改”是标题/描述/发布状态；如需替换已有资源文件，以新资源/新 SHA-256 上传处理，未来若新增复用同 resourceId 的版本接口须另立契约/迁移并重新验证预览缓存键。当前未声称已支持原地替换。
4. **环境限制**：本机无独立 JDK 17（用 JBR 21 + Maven release 17 运行），未在 Linux/JDK17 实跑；Docker/Nginx/HTTPS 与备份恢复未复测（这是朱家琦的部署范围）；资源存储/分片/数据库的真实失败恢复只做了目录与事务级检查，无压测、无多实例并发验证。
5. **浏览器覆盖有限**：真实 Chrome 冒烟只做教师资源分片/续传/下载与公告基本操作；未跑全角色全部弹窗和错误分支、不同视口或移动端，不等于 E2E 全覆盖。后端集成测试覆盖文件边界和权限。
6. **工作流**：本分支从 PR #8 的 `a9ca7e2` 新建，未改 main、未 push、未创建 PR；PR #7/#8 仍未合并。合并前需评审，PR 号/合并顺序由组内决定。
7. **状态/删除口径**：公告/资源状态允许三枚举间更新（未定义额外迁移状态机）；`DELETE` 为物理删除，资源无回收站，共享 blob 最后引用才清理。若组会确定更严格状态/回收规则，需变更契约 + 测试后收紧。
