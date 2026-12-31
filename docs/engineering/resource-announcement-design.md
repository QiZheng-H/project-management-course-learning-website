# M2 / 1.3.2 课程资源与公告设计约定

> 状态：已按黄琦铮分工实现（2026-12-27，分支 `feat/1.3.2-m2-resources-announcements`）。  
> 接口唯一事实来源为 [OpenAPI v1.2.0](../api/openapi-v1.yaml)；本文解释接口背后的数据、存储、校验、断点续传与安全约束。  
> 范围仅含 1.3.2 资源服务与 1.2.3 教师资源/公告管理所需接口。文件转换/在线预览（1.3.4，王浩天）、学员资源区/公告栏页面（1.1.7/朱文清）、留言板（1.1.6）不在本文实现范围。

## 1. 表与所有权

迁移 `backend/src/main/resources/db/migration/V4__resources_and_announcements.sql` 新增 4 张表，只由 `com.spm.resource` 与 `com.spm.course` 的 1.3.2 服务写入：

| 表 | 用途 | 关键约束 |
|:---|:---|:---|
| `resource` | 资源元数据头：课程、标题、描述、发布状态、原始名、相对 `storage_key`、扩展名、MIME、大小、SHA-256、审计字段 | FK `course_id`；CHECK 状态、大小 > 0、SHA-256 长度 64；课程/状态与 SHA 索引 |
| `resource_upload_session` | 一次上传的指纹与分片配置：课程、标题、描述、文件名/扩展、类型、大小、SHA-256、`chunk_size`、`total_parts`、状态、上传人、完成资源、时间 | 状态 `UPLOADING/COMPLETED/CANCELLED`；大小/分片>0；FK 课程/资源/上传人；上传人+指纹查询索引 |
| `resource_upload_part` | 已收到分片编号与字节数（文件在 `uploads/<uploadId>/<partNumber>.part`） | `UNIQUE(upload_id, part_number)`；FK upload 级联；编号/大小 > 0 |
| `announcement` | 课程公告标题、正文、状态、`pinned`、发布时间与审计字段 | FK course 级联；CHECK 状态；`published_at` 与 `PUBLISHED` 成对；`(course_id,pinned)` 等索引 |

`resource.status` / `announcement.status` 枚举均为 `DRAFT/PUBLISHED/ARCHIVED`。`resource` 与 `announcement` 无删除历史表，`DELETE` 是物理删除；`resource` 的 blob 仅在无其它 `resource.storage_key` 引用时清理。

## 2. 本地文件存储

- 根目录：`SPM_STORAGE_ROOT`（开发默认 `./data/files`；相对路径按仓库根目录解析）。目录布局：`blobs/<sha256前2位>/<sha256>`、`uploads/<uploadId>/<part>.part`、`tmp/`。
- 文件本体**不存 H2、不存 Nginx 静态根**，数据库仅保存相对 `storage_key`。下载必须经 JWT 与 `CourseAccessService` 可见性校验后由后端流式返回；不暴露物理路径、密钥或数据库文件。
- 原始文件名只用于展示和 `Content-Disposition`：去除路径分隔符、控制字符、首尾空白并限制 255 字符；**内部路径从不使用原始文件名**，因此不存在路径穿越/同名覆盖。写入采用临时文件 + 原子 move；完成/重复上传不覆盖已有 blob。
- 同样的 SHA-256 内容仅存一份 blob，可被多条 `resource` 元数据引用（秒传/直接重复上传）；删除仅在最后一个引用清理时移除物理文件。
- 上传会话只用数值 `uploadId` 和 SQL 参数寻址；所有文件路径由服务端生成/校验。`resource_upload_session.uploader_id` 与 `resource.created_by` 均来自服务端 `UserPrincipal`。

## 3. 上传策略与内容强校验

默认值（Q-01 尚未获教师回填时的工程默认，不是需求确认值，均可用环境变量调整）：

| 项 | 环境变量 | 默认 |
|:---|:---|:---|
| 扩展名白名单 | `SPM_STORAGE_ALLOWED_EXTENSIONS` | `.docx,.pptx,.md` |
| 单文件字节上限 | `SPM_STORAGE_MAX_FILE_SIZE_BYTES` | `52428800`（50 MiB） |
| 分片字节大小 | `SPM_STORAGE_CHUNK_SIZE_BYTES` | `5242880`（5 MiB） |

`SPM_MULTIPART_MAX_FILE_SIZE` / `SPM_MULTIPART_MAX_REQUEST_SIZE`（默认 `60MB`/`64MB`）是 Spring multipart 协议层余量配置，不替代应用层 50 MiB 校验。Q-01 的旧 `.doc/.ppt` 不纳入默认白名单，后续若教师确认再配置扩展名并补预览适配；不得谎称 Q-01 已关闭。

遵循 D4 预研“上传/入队前拒绝伪装文件”的门禁（只实现资源服务输入门禁，**不等同于完成预览转换**）：

1. 扩展名服务端取小写白名单，不信任客户端 `Content-Type`；
2. 原始大小 >0 且 ≤ 应用上限；
3. `.docx` 必须是可读 ZIP/OOXML，含 `[Content_Types].xml` 与 `word/document.xml`；`.pptx` 必须含 `[Content_Types].xml` 与 `ppt/presentation.xml`；限制条目数 2048、解压总量 200 MiB、压缩比 100 倍；
4. `.md` 必须是可解码 UTF-8，拒绝 NUL 字符；空文件直接拒绝；
5. 分片合并在整体 SHA-256 通过后再跑内容校验，全部通过才创建资源元数据/blob；校验失败返回 422 / 42201，不创建残缺资源。

## 4. 接口与断点续传流程

资源元数据/DIRECT：

- `GET /api/v1/resources/policy` 读取策略；
- `GET /api/v1/resources?courseId=` 列表；`GET /api/v1/resources/{id}` 详情；`PUT` 更新元数据/状态；`DELETE` 删除；`GET .../download` 受保护下载；
- `POST /api/v1/resources` 为普通小文件 multipart 直传（`courseId/title/description/file`），成功后资源为 `DRAFT`，须 `PUT` 到 `PUBLISHED` 学员才可见。

大文件/分片（独立前缀 `/api/v1/resource-uploads`，避免与 `/resources/{resourceId}/download` 的路径模板歧义）：

1. 浏览器读取文件，用 Web Crypto 计算整体 SHA-256，调用 `POST /api/v1/resource-uploads`（courseId、title、description、fileName、fileSize、sha256）。
2. 服务端按 `chunkSize` 算 `totalParts`；前端从响应取得 `uploadId/chunkSize/totalParts/uploadedParts`。
3. 若 `uploadedParts` 已包含部分分片，跳过这些编号；对每个缺失 `partNumber` 调用 `PUT /api/v1/resource-uploads/{uploadId}/parts/{partNumber}`（multipart `file`）。每片字节数由服务端按 `chunkSize`/最后一片余数校验；重复同编号可重试覆盖。
4. `POST /api/v1/resource-uploads/{uploadId}/complete` 检查 `uploadedParts` 是否覆盖 1..totalParts、合并大小/整体 SHA-256/内容门禁，然后写 blob 并创建 `DRAFT` 资源，返回 `resourceId` 与 `COMPLETED`；再次 complete 幂等返回同一资源。
5. 断网/刷新/页面重开后重新选择**同一文件**：同一上传人/课程/文件名/大小/SHA-256/分片配置再次 init 会复用 `UPLOADING` 会话并返回已有 `uploadedParts`，只补缺失片。若同一 SHA-256/大小/扩展名已有可用 blob，init 直接创建新 `DRAFT` 资源并返回 `COMPLETED`（秒传）。
6. `DELETE /api/v1/resource-uploads/{uploadId}` 取消 UPLOADING 并清理分片文件（幂等；COMPLETED 返回 409）。`GET .../{uploadId}` 返回服务端当前有效分片（文件不存在/大小不符的 DB 记录不计入，故实际续传仍安全）。

上传会话只能由 uploader 或 ADMIN 查询/操作（ADMIN 不绕过课程团队校验）；`getResourcePolicy`、资源列表/详情/下载对已登录角色开放并按课程数据范围裁剪。

## 5. 权限与错误口径

- `ADMIN`：全部课程资源/公告的读与管理；`TEACHER`：仅 `CourseAccessService.canTeach`（自己在课程教学团队）的课程资源/公告；写接口只检查 `canTeach`，不额外要求 `LEAD_TEACHER`（工作包 1.2.3 面向本课程教学团队）；`STUDENT`：仅已选且课程 `PUBLISHED` 时读/下载 `PUBLISHED` 资源、读 `PUBLISHED` 公告，不能写。
- 角色入口：资源上传/编辑/删除/依赖角色的上传会话接口与公告写接口均为 `TEACHER` 或 `ADMIN`，学员 403；未登录 401；团队外/不可见 404（不泄露课程/资源是否存在）。
- 状态/冲突：已完成上传取消、已取消会话继续上传/完成等 409 / 40901；文件类型/大小/容器/UTF-8/SHA-256/缺片 422 / 42201；标题/正文/分页/枚举/分片号或分片字节数不合法 400 / 40001（缺 multipart part 40002）；从未新增 1.3.2 专属错误码。

## 6. 公告规则

- 允许 `DRAFT/PUBLISHED/ARCHIVED` 状态，`POST` 默认 `DRAFT`、`pinned=false`。首次进入 PUBLISHED（含 ARCHIVED 后再发布）时写 `publishedAt=now`；保持 PUBLISHED 的编辑不刷新它；进入 DRAFT/ARCHIVED 清空它。DB CHECK 兜底禁止两者矛盾。
- `PATCH /announcements/{id}/pin` 只改 `pinned` 和更新时间。列表按 `pinned DESC`、`COALESCE(published_at, updated_at) DESC`、`id DESC` 排序。草稿可以预先置顶保存，但学员列表/详情只读 PUBLISHED，所以发布前永远不可见；发布后才置顶生效。
- `GET /announcements?courseId=&status=` 对教师可筛选任意状态；对学员强制 PUBLISHED（即使传 DRAFT/ARCHIVED 也不能返回）。`DELETE` 物理删除；写操作均记录 `updated_at/by`。

## 7. 预览接口的衔接（1.3.4 边界）

本分支不实现 `/api/v1/previews` 或文件转换。1.3.4 王浩天可将 `resource` 的 `id`、`sha256`、`extension`、`file_size` 作为预览缓存键/输入；资源被替换/重新上传后 SHA-256 改变即可让旧缓存自然不命中。预览状态/缓存文件由 1.3.4 自己的表/目录管理，本模块不会替它建预览表。R04 的 Word/PPT/Markdown 在线预览是必须范围，当前仅完成资源上传与下载，**不把下载冒充在线预览验收**。

## 8. 测试与运维

- 自动化：`ResourceM2IntegrationTest` 6、`AnnouncementM2IntegrationTest` 3；与既有 45 个用例合计 **54** 个（`./mvnw test` 全绿，2026-12-27）。前端 `npm run type-check` / `npm run build`、Redocly、真实 Chrome 冒烟见 [M2 资源与公告系统测试记录](../acceptance/M2-resource-announcement-system-test.md)。
- 测试用独立内存 H2；资源存储测试通过 `@DynamicPropertySource` 指向系统临时目录，不污染 `data/`；`application-test.yml` 默认 `SPM_STORAGE_ROOT=./backend/target/test-files`（已被忽略）。
- 运维：`SPM_STORAGE_ROOT` 挂载持久化卷并和 H2 一同备份/恢复；每日备份范围包含 `uploads/`；不要让 Nginx 直接静态暴露上传目录；若部署环境配置了自定义最大文件/扩展名，同步 `SPM_MULTIPART_MAX_*` 和在组会/需求记录中说明——Q-01 仍未获教师确认。
