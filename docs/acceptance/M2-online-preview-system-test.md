# M2 / 1.3.4 文件转换与在线预览系统测试记录

- **日期**：2026-12-31
- **负责人**：王浩天（主线集成与文档由当前会话统一完成）
- **分支/PR**：`feat/1.3.4-resource-preview`，PR #17（已合并到 `main`）；主线文档与最终回归同步见 PR #18
- **状态**：应用实现、自动化测试、真实 LibreOffice 转换、真实 HTTP 端到端与真实浏览器三角色人工走查均已完成；按 [M2 本地收尾范围与验收口径](M2-local-scope-decision.md)，本项目不部署，自动化 E2E、Linux/Docker 运行与生产验收签字不作为本次本地收尾阻塞，也不表述为已完成。
- **契约**：OpenAPI v1.4.0，累计 55 个操作（原 52 + 在线预览 3）。

## 1. 交付范围

### 1.1 后端接口

| 方法 | 路径 | 说明 |
|:---|:---|:---|
| `GET` | `/api/v1/resources/{resourceId}/preview` | 查询预览状态，无副作用 |
| `POST` | `/api/v1/resources/{resourceId}/preview` | 发起或加入转换；排队/转换中 202，终态或 Markdown 200 |
| `GET` | `/api/v1/resources/{resourceId}/preview/content` | 读取预览内容；Office 返回 `application/pdf`（inline），Markdown 返回 `text/markdown; charset=utf-8` |

- 权限与资源下载复用同一口径：学员必须已选且课程/资源为 PUBLISHED，教师限所属教学团队，管理员可访问全部课程；不可见统一按 404，未登录 401。
- 支持 `.docx/.pptx` 与 `.md`；`.doc/.ppt` 默认不支持并返回 `422 / 42202`。
- 新增错误码：`PREVIEW_NOT_READY`(40902/409)、`PREVIEW_FAILED`(40903/409)、`PREVIEW_UNSUPPORTED_TYPE`(42202/422)、`PREVIEW_SOURCE_INVALID`(42203/422)、`PREVIEW_SOURCE_TOO_LARGE`(42204/422)、`PREVIEW_QUEUE_FULL`(50301/503)、`PREVIEW_CONVERTER_UNAVAILABLE`(50302/503)。失败响应只返回稳定码与用户安全提示，内部 stderr、临时路径和命令不对外泄露。
- 不新增数据库表或 Flyway 迁移（最新为 V5）；任务状态在 JVM 内存，PDF/Markdown 预览缓存与临时工作目录位于 `SPM_PREVIEW_CACHE_ROOT`、`SPM_PREVIEW_WORK_ROOT`（默认 `./data/preview`、`./data/preview-work`）。

### 1.2 转换与缓存实现

- `com.spm.preview` 新增配置、转换器、服务、缓存、PDF 校验、控制器、DTO 与模型；外部调用真实 `soffice.com`，每次转换使用独立工作目录、用户配置与日志，按扩展名指定 `writer_pdf_Export` / `impress_pdf_Export`。
- 超时/取消使用 `taskkill /T /F` 与 `ProcessHandle.descendants()` 清理进程树；有界线程池异步执行、同资源单飞去重、可重试失败按 `max-attempts` 重试；状态 `QUEUED → CONVERTING → READY/FAILED`。
- 缓存键为 `sha256(resourceId|resourceSha256|converterId|pdf-v1)`；输出 PDF 校验 `%PDF-`、`%%EOF`、`startxref`、页数、大小等；资源删除或新版本发布时驱逐旧缓存。
- 主要默认配置：最大并发 2、队列容量 8、超时 60s、最大尝试 2、源文件上限 50 MiB、PDF 上限 100 MiB、最多 500 页、转换器版本 `26.2.4`；支持 `SPM_PREVIEW_LIBREOFFICE_EXECUTABLE` 及 `SPM_SOFFICE` 回退/自动探测。

### 1.3 前端

- 新增公共组件 `ResourcePreviewDialog.vue`、`usePdfViewer.ts`、`utils/markdown.ts`，接入学员资源页与教师资源页操作列（保留原下载按钮）。
- docx/pptx 经后端转 PDF 后由 `pdfjs-dist@4.10.38` 按页 canvas 渲染（本地 worker，不依赖 CDN），支持翻页、跳页、缩放/适应宽度、取消与资源释放；Markdown 由 `markdown-it@14.1.0`（`html:false`）与 `DOMPurify@3.2.4` 严格白名单净化后渲染。
- 未就绪约 1.2 秒轮询；失败/超时显示稳定中文提示并提供下载原文件降级与可重试入口。
- 新增锁定依赖：`markdown-it@14.1.0`、`dompurify@3.2.4`、`pdfjs-dist@4.10.38`、`@types/markdown-it@14.1.2`。

## 2. 后端自动化测试

执行环境：JDK 17，`cd backend; $env:JAVA_HOME='C:\Program Files\Java\jdk-17'; .\mvnw.cmd test`。

- 结果：**Tests run: 89, Failures: 0, Errors: 0, Skipped: 3；BUILD SUCCESS**（约 56.8s）。
- 默认执行的 86 个测试全部通过；3 个 skipped 为未开启 `SPM_REAL_LIBREOFFICE_TEST` 时的可选真实 LibreOffice 用例，默认单测/集成测试不依赖本机 LibreOffice。
- 新增测试：
  - `PreviewIntegrationTest`：6 个，覆盖权限/数据可见性/状态流转/内容类型/失败与错误边界等。
  - `PreviewQueueIntegrationTest`：3 个，覆盖有界队列、并发与任务调度规则。
  - `PdfOutputValidatorTest`：9 个，覆盖 PDF 输出结构/大小/页数与非法输出拒绝。
  - `PreviewCacheTest`：8 个，覆盖缓存键、发布、驱逐、路径隔离与残留清理等。
  - `LibreOfficePreviewConverterRealTest`：3 个，需 `SPM_REAL_LIBREOFFICE_TEST=true` 才执行。
  - `FakeOfficePreviewConverter`：测试替身。
- 修改 `InfrastructureIntegrationTest`：契约操作由 52 更新为 55，断言运行时路径/operationId/`implemented` 标记与预览路径一致；`application-test.yml` 为测试配置独立预览目录。

## 3. 真实 LibreOffice 转换测试

- 环境：LibreOffice Portable 26.2.4.2（`SPM_REAL_LIBREOFFICE_TEST=true`，`LibreOfficePreviewConverterRealTest`）。
- 结果：**3 tests, 0 failures/errors；约 34.9s**。
  - docx `spm_course_comprehensive.docx` → PDF **488,328 字节 / 3 页**，约 17.3s，使用 `writer_pdf_Export`。
  - pptx `spm_course_deck.pptx` → PDF **443,490 字节 / 5 页**，约 15.9s，使用 `impress_pdf_Export`。
  - 超时用例：925ms 触发 `PREVIEW_TIMEOUT`，尝试目录清理完毕，无残留 `soffice` 进程（日志 `backend/target/real-lo-test.log`）。
- 非法样例：`empty.docx`、`empty.pptx`、`corrupt_truncated.docx`、`image_as.pptx`、`plain_text_as.docx` 均在进入转换前被 `validateContent` 拒绝。

## 4. 真实 HTTP 端到端验证

方式：打包后运行真实 jar + 本机 LibreOffice + 独立临时 H2/存储，端口 18080；测试后已停止进程。

- **docx**：教师 `POST` → 202 QUEUED → 轮询约 17.52s 得到 READY；`GET /preview/content` 200、`%PDF-1.7`、488,328 字节/3 页、inline、`nosniff`、`private, no-store`；学员读取同一资源 SHA 缓存命中，再 `POST` 返回 200 READY 且不重转；原文件下载与源文件一致。
- **pptx**：教师草稿资源 `POST` 202 → 约 17.50s READY，PDF 443,490 字节/5 页；草稿状态下学员 `GET/POST` 均 404 / 40401，发布后学员 `GET` 200 READY。
- **Markdown**：`READY/MARKDOWN`，内容 200、`text/markdown;charset=utf-8`、inline、`nosniff`、`private, no-store`、`CSP: default-src 'none'; sandbox`；保留原始 XSS 负例，由前端净化渲染。
- **权限与非法输入**：未登录预览/内容 401 / 40101；管理员 200 READY；上传空文件 400 / 40001，其余伪装/损坏样例 422 / 42201。

## 5. 前端验证与安全用例

- `cd frontend; npm run type-check`：exit 0。
- `npm run build`：exit 0（约 16.43s），pdf.js 独立 chunk 约 365.12 kB、worker 本地打包、预览弹窗 chunk 约 141.03 kB；主线合并后再次执行构建通过（1566 个模块转换，产物包含新预览 chunk）；最终主线 `npm ci` 后再次通过（1650 个模块，约 12.6s）。
- Markdown XSS 实测：在临时目录使用 jsdom + Node 22 直接运行 `frontend/src/utils/markdown.ts`，**32 个用例全部通过**；raw `<script>`、`<img onerror>`、`javascript:` 链接、`iframe`、`svg onload`、`style`、`data:` 图片、`form` 等均被转义/移除，正常标题/列表/表格/代码块/https 链接与图片保留（临时脚本未提交）。

### 5.1 主线最终回归（2026-12-31）

- `npm ci` 补齐锁定的预览依赖后，`npm run type-check` 与 `npm run build` 均通过（1650 个模块，构建约 12.6s）。
- 修正 `docs/api/openapi-v1.yaml` 中 `ErrorResponse.code` 的枚举以包含 7 个预览错误码（40902/40903/42202/42203/42204/50301/50302）后，Redocly CLI 2.94.0 `lint --extends=minimal` 输出 `valid`，0 warning/error，退出码 0；`InfrastructureIntegrationTest`（6 个测试）单独重跑通过。
- 最终 `main` 全量后端测试：**Tests run: 89, Failures: 0, Errors: 0, Skipped: 3**；15 个测试类中 86 个默认用例通过，3 个 `LibreOfficePreviewConverterRealTest` 可选用例跳过（此前开启 `SPM_REAL_LIBREOFFICE_TEST=true` 的 3 个真实转换用例已全部通过）。

### 5.2 真实浏览器三角色人工走查（2026-12-31）

- 环境：Windows 11 + Microsoft Edge 真实窗口，隔离临时 H2/存储与预览目录，后端 `localhost:8080`、前端 `localhost:5173`，本机 LibreOffice Portable 26.2.4.2；不触碰开发库 `data/`，走查后清理临时文件并停止进程。
- 教师端：通过“资源管理”页面上传并发布三个合成样例（`spm_course_comprehensive.docx`、`course_preview_route.md`、`spm_course_deck.pptx`）。分别在真实预览弹窗验证：docx 显示第 1/3 页并翻到第 2/3 页，中文、表格排版正常；pptx 显示第 1/5 页中文封面；Markdown 标题、引用、表格正常渲染，原文中的 `<img onerror>` 与 `<script>` 以纯文本显示、未执行。
- 学员端：课程资源页列出这 3 个已发布资源；打开 docx 预览成功（显示第 1/3 页，命中已生成缓存）。留言板可发表留言；教师端“留言管理”能看到该主留言，点击删除出现二次确认弹窗，确认后删除成功且列表归零。
- 管理员端：工作台显示 4/4 能力已开放；依次打开“全部课程”“题库与组卷”“测验与成绩”“成绩查询”，页面角色标识为管理员端、显示 SPM-DEMO 的真实数据，成绩查询页为只读且无发布按钮。
- 覆盖边界：这是人工交互走查，不是自动化 E2E；未逐项穷举所有错误分支、导入/批改等弹窗、移动端与不同视口。按本地收尾口径不再将自动化 E2E 列为待办。

## 6. 已知限制与本地收尾边界

1. 仅支持 `.docx/.pptx/.md`，不支持 `.doc/.ppt`，不声称全格式支持。
2. 合法但无可见内容的 OOXML 可能由 LibreOffice 输出 1 页空白 PDF；结构校验无法区分“设计空白”与“意外空白”。空文件/损坏/伪装输入已前置拒绝。
3. 任务状态在 JVM 内存、工作目录启动时清理，按单实例设计；多实例需独立 `work-root` 或后续引入外部任务表/对象存储。缓存清理为被动式（资源删除、同资源新键发布、启动清理 tmp/work），无容量 LRU；重启后按需重新转换。
4. 超时/进程树清理在 Windows 已实测；Linux/macOS 的 `descendants()+destroyForcibly()` 路径未在对应系统实测。Windows 无法设置 POSIX 属主权限，依赖路径归一化、缓存键白名单与非 Web 目录。
5. 真实转换依赖部署机的 LibreOffice 与中文字体；首次冷启动约十余秒，默认超时 60s；应同步锁定转换器版本并在升级 LO/字体后调整 `SPM_PREVIEW_CONVERTER_VERSION` 失效旧缓存。
6. 前端 PDF 交互已完成 type-check/build、真实接口验证、渲染工具单测与真实浏览器人工走查；**未做真实浏览器自动化 E2E**，按 [M2 本地收尾范围与验收口径](M2-local-scope-decision.md) 不列为本次待办。`403` 角色入口由既有鉴权测试覆盖，预览复用下载数据范围校验。
7. 当前后端 Dockerfile 未安装 LibreOffice/中文字体，Compose 未挂载预览缓存/工作目录；**本次本地收尾不交付部署**，Linux/Docker/容器内 Office 预览未实测，保留为已知限制；如未来恢复部署计划，需扩展镜像与部署配置并实测（Markdown 预览不依赖 LibreOffice）。
8. 本记录不替代教师/产品验收签字；Q-01 中旧格式与大小上限等产品口径历史记录未确认，本次本地范围按 [M2 本地收尾范围与验收口径](M2-local-scope-decision.md) 使用工程默认值并明确标注，不表示教师或组会已追认。
