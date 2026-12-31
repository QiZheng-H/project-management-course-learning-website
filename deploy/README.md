# deploy · 部署与运维

> **状态（1.3.3 预部署配置，2026-12-26；2026-12-31 同步 M2 实现边界）：已提供后端/前端 Dockerfile、Nginx HTTP/HTTPS 配置、Docker Compose（基础 HTTP + HTTPS 覆盖）、环境变量模板、每日备份与恢复脚本。** 本地开发与演示仍可不使用 Docker；容器拓扑只包含 Nginx 与 Spring Boot 后端，不包含任何数据库容器，H2 2.x 随后端进程运行并落宿主机挂载目录。**1.3.4 资源在线预览已在应用代码实现并通过本地真实 LibreOffice/HTTP 验证，但当前 Dockerfile 与 Compose 仍未安装 LibreOffice、未注入预览缓存/工作目录挂载，因此容器内 Office 预览不可用、Markdown 预览可用；部署镜像/Linux 环境适配仍待完成。** 当前开发机 Docker daemon 未启动，只完成 `docker compose config` 静态合并校验与 `bash -n` 脚本语法检查；镜像构建、容器启动、HTTPS 证书握手、备份恢复演练与容器内 LibreOffice 转换尚未执行，不声称已上线验证。

## 职责

让 SPM 能在单台 Linux 服务器上可重复地部署、验证、备份和恢复。部署负责人：朱家琦；应用架构与配置由王浩天配合。1.3.3 已补齐预部署所需文件；1.3.4 在线预览的应用实现已合并，但部署镜像内的 LibreOffice/字体/预览目录与 Linux/Docker 实测仍待后续执行，实际部署验收尚未完成。

## 部署拓扑

```text
浏览器 ──HTTP/HTTPS──▶ Nginx :80/443（frontend 容器）
                   ├─ /        → frontend 构建静态文件 dist/
                   └─ /api/**  → Spring Boot :8080（反向代理）
                                   ├─ H2 2.x 嵌入式文件库（backend 容器内进程，无数据库容器、无端口）
                                   ├─ 宿主机 data/spm/ 挂载到 /var/lib/spm/data（H2 文件）
                                   ├─ 宿主机 uploads/ 挂载到 /var/lib/spm/uploads（资源文件与分片/临时目录）
                                   └─ LibreOffice Headless（应用已支持外部调用；当前镜像未安装，Office 预览部署待补）
```

- 架构仍是单机、单后端实例、一个构建产物、一个 H2 文件数据库；**禁止引入 MySQL 或任何外部数据库容器**，不使用 3306 端口。
- 当前 Compose 只编排 `frontend`（Nginx + 构建产物）与 `backend`；H2 数据文件通过宿主机绑定目录持久化，容器内 `SPM_DB_PATH=/var/lib/spm/data/spm`，不写在容器可写层。
- 多个后端副本同时打开同一个 H2 文件会损坏/锁库，因此不做多实例或集群。
- Nginx 只反向代理 `/api/`，不对外暴露 Actuator 或 H2；后端 `expose: 8080` 仅在 Compose 内网可见，不映射到宿主机端口。

## 文件状态

| 文件／目录 | 状态 | 说明 |
|:---|:---|:---|
| `.env.example` | 已提供 | 环境变量模板：JWT、H2 路径/账号口令、存储目录、`SPRING_PROFILES_ACTIVE=dev`；不含真实密钥 |
| `.env` | 本地生成、不入库 | 由 `.env.example` 复制，`.gitignore` 已忽略 `.env`、`.env.*`，仅放行 `.env.example`；**不要提交** |
| `docker-compose.yml` | 已提供（1.3.3；未含 1.3.4 预览环境） | `frontend` + `backend` 两个服务；仅编排 Nginx 与 Spring Boot，后端内嵌 H2，无数据库容器；含后端健康检查与目录绑定挂载；当前未挂载预览缓存/工作目录，Office 预览需扩展后再部署 |
| `docker-compose.https.yml` | 已提供（1.3.3） | 在基础配置上追加 `443:443`、只读挂载 `deploy/certs/` 与 `frontend/nginx/https.conf` |
| `../backend/Dockerfile` | 已提供（1.3.3；未内置 LibreOffice） | 多阶段构建：`eclipse-temurin:17-jdk-jammy` 编译打包，`17-jre-jammy` 运行；当前仅安装 `curl` 供健康检查，不含 LibreOffice 与中文字体，也未把预览缓存/工作目录纳入卷；固定非 root 用户 `spm`（UID/GID `10001`） |
| `../frontend/Dockerfile` | 已提供（1.3.3） | `node:20-alpine` 执行 `npm ci` 与 `npm run build`，产物复制到 `nginx:1.27-alpine` |
| `../frontend/nginx/default.conf` | 已提供（1.3.3） | HTTP：SPA `try_files`、`/api/` 反向代理到 `backend:8080`、Gzip、基础安全响应头、`client_max_body_size 6m` |
| `../frontend/nginx/https.conf` | 已提供（1.3.3） | HTTPS：80 跳转 443、TLS 1.2/1.3、HSTS、证书路径 `/etc/nginx/certs/fullchain.pem` 与 `privkey.pem`、其余同 HTTP |
| `backup.sh` | 已提供（1.3.3） | 停止后端写入 → 归档宿主机 `data/` 与 `uploads/` 为 `deploy/backups/spm-backup-<时间戳>.tgz` → 启动后端；清理 14 天前归档 |
| `restore.sh` | 已提供（1.3.3） | 需 `CONFIRM_RESTORE=YES`；停止后端 → 删除宿主机 `data/`、`uploads/` → 解压指定归档 → 启动后端 |
| `backups/`、`certs/` | 运行目录、不入库 | 已加入 `.gitignore`；备份包与证书私钥不得提交 |

> 本地开发仍走根 [README 快速开始](../README.md#快速开始)：JDK 17 + Node.js + `deploy/.env`，后端 `spring-boot:run` 与前端 `npm run dev`，不需要 Docker。容器方式用于 Linux 服务器预部署/演示；本仓库当前没有在真实 Docker 或 Linux 环境启动验证过这些文件。

## 环境变量模板

| 变量 | 本地开发示例 | 说明 |
|:---|:---|:---|
| `SPM_JWT_SECRET` | `deploy/.env.example` 中的占位值 | HMAC-SHA256 签名密钥，**至少 32 字节**；部署前必须换成安全随机值，仓库不提交真实值 |
| `SPM_JWT_TTL_MINUTES` | `120` | JWT 有效分钟数，必须为正整数 |
| `SPM_DB_PATH` | `./data/spm` | H2 文件库基路径（实际生成 `spm.mv.db`）；相对路径由后端按**仓库根目录**解析；生产建议绝对路径或挂载卷路径 |
| `SPM_DB_USERNAME` | `spm_dev` | 本地 H2 连接账号，首次创建文件时生效，后续重启须保持一致 |
| `SPM_DB_PASSWORD` | `dev-only-change-this-password` | 本地 H2 口令占位；生产必须由部署环境注入独立强口令，不写入仓库 |
| `SPM_STORAGE_ROOT` | `./data/files` | 资源文件与分片临时目录；容器中为 `/var/lib/spm/uploads`，不放在 Nginx 静态根下；须和 H2 一起备份 |
| `SPM_STORAGE_MAX_FILE_SIZE_BYTES` | `52428800` | 应用层单文件字节上限（默认 50 MiB）；Q-01 未确认前为工程默认、可配置 |
| `SPM_STORAGE_CHUNK_SIZE_BYTES` | `5242880` | 服务端分片大小（默认 5 MiB），前端从 `/resources/policy` 获取并按其上传 |
| `SPM_STORAGE_ALLOWED_EXTENSIONS` | `.docx,.pptx,.md` | 扩展名白名单；旧 `.doc/.ppt` 待 Q-01 确认后再增加，未纳入默认值 |
| `SPM_MULTIPART_MAX_FILE_SIZE` / `SPM_MULTIPART_MAX_REQUEST_SIZE` | `60MB` / `64MB` | Spring multipart 协议上限，须给 50 MiB 应用限制和协议封装留余量 |
| `SPRING_PROFILES_ACTIVE` | `dev` | Compose 默认使用 `dev`（加载 V2 演示账号与 V3 演示课程/测验）；生产必须改为 `prod` 并另行初始化正式教师/管理员账号 |

- **1.3.4 在线预览环境变量（应用已支持，部署模板尚未纳入）**：`SPM_PREVIEW_CACHE_ROOT`（默认 `./data/preview`）、`SPM_PREVIEW_WORK_ROOT`（默认 `./data/preview-work`）、`SPM_PREVIEW_MAX_CONCURRENCY`（2）、`SPM_PREVIEW_QUEUE_CAPACITY`（8）、`SPM_PREVIEW_TIMEOUT`（60s）、`SPM_PREVIEW_MAX_ATTEMPTS`（2）、`SPM_PREVIEW_MAX_SOURCE_BYTES`（52428800）、`SPM_PREVIEW_MAX_PDF_BYTES`（104857600）、`SPM_PREVIEW_MAX_PDF_PAGES`（500）、`SPM_PREVIEW_CONVERTER_VERSION`（`26.2.4`）、`SPM_PREVIEW_LIBREOFFICE_EXECUTABLE`（留空自动探测，可回退 `SPM_SOFFICE`）。容器部署时应将缓存/工作目录挂到持久卷、确保 `spm` 用户可写，并在后端镜像安装 LibreOffice（Writer/Impress 或完整套件）与中文字体；这些改动与容器实测尚未完成，不把本地 Windows 验证等同于 Linux/Docker 验证。

使用方式：

```powershell
# 仓库根目录；仅本地开发
Copy-Item deploy\.env.example deploy\.env
# 按需修改本地占位值；dev 配置从 backend/ 或仓库根启动时会自动读取该文件
```

```bash
cp deploy/.env.example deploy/.env
```

- `application-dev.yml` 按启动目录可选导入 `./deploy/.env` 或 `../deploy/.env`；操作系统环境变量优先。也可以不使用 `.env` 文件，直接导出环境变量。
- `application-prod.yml` **不读取仓库内 `.env`**、不加载 `db/dev` 演示种子；生产启动必须显式激活 `prod` profile 并注入全部敏感变量。当前 `prod` 执行共享迁移 `V1__init.sql`、`V4__resources_and_announcements.sql`、`V5__course_messages.sql`（不执行 dev 种子 V2/V3），不会创建任何正式账号；生产环境的教师/管理员账号初始化仍需运维流程或后续迁移脚本补充。
- 测试 profile 使用独立内存 H2，不读取 `deploy/.env`，不触碰 `data/`。

## HTTP 预部署（Linux + Docker Compose）

以下步骤用于课程演示/预部署，默认激活 `dev`，会加载 `teacher01`、`student01`、`admin01` 与 `SPM-DEMO` 演示课程。需要 Docker Engine 与 Compose v2 插件，且执行用户在 `docker` 组或有相应权限。

```bash
# 在仓库根目录执行
cp deploy/.env.example deploy/.env
# 编辑 deploy/.env：至少替换 SPM_JWT_SECRET、SPM_DB_PASSWORD，保留 SPRING_PROFILES_ACTIVE=dev

mkdir -p data/spm uploads deploy/backups
sudo chown -R 10001:10001 data/spm uploads

docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build
docker compose -f deploy/docker-compose.yml --env-file deploy/.env ps
```

- `data/spm` 与 `uploads` 以绑定挂载方式进入后端容器。后端以非 root 用户 `spm`（UID/GID `10001`）运行，因此 Linux 宿主机目录必须先改属主，否则 H2 无法创建数据库文件。
- 首次启动后端会在容器内执行 Flyway：dev 配置应用 V1、V2、V3、V4、V5；前端容器静态站点监听宿主机 `80`，`/api/` 反向代理到 Compose 内网 `backend:8080`。当前镜像未安装 LibreOffice，容器内 Office 文件预览会返回转换器不可用，Markdown 预览不受影响；需按上文扩展镜像与预览卷后再做容器验收。
- 验证：浏览器打开 `http://<服务器地址>/login`，用 `teacher01 / Teacher@123` 或 `student01 / Student@123` 登录；后端健康检查可用 `docker compose -f deploy/docker-compose.yml --env-file deploy/.env exec backend curl -fsS http://localhost:8080/actuator/health`，应返回 `{"status":"UP"}`。Nginx 不对外代理 Actuator。
- 查看日志：`docker compose -f deploy/docker-compose.yml --env-file deploy/.env logs -f backend`；停止并移除容器：`docker compose -f deploy/docker-compose.yml --env-file deploy/.env down`（不会删除宿主机 `data/`、`uploads/`）。
- 升级前先执行一次备份，再 `up -d --build` 重建镜像；后端必须保持**单实例**，不要用 `--scale backend=2` 或同时启动两个后端进程打开同一 H2 文件。

## HTTPS 配置

1. 获取证书后放置为 `deploy/certs/fullchain.pem` 与 `deploy/certs/privkey.pem`；目录已忽略，不得提交。私钥权限只授予部署用户与容器可读范围。
2. 使用基础配置 + HTTPS 覆盖配置启动：

```bash
docker compose \
  -f deploy/docker-compose.yml \
  -f deploy/docker-compose.https.yml \
  --env-file deploy/.env \
  up -d --build
```

- 覆盖配置把前端容器端口扩展为 `80:80` 与 `443:443`，只读挂载 `deploy/certs` 到 `/etc/nginx/certs`，并把容器内 Nginx 站点配置替换为 `frontend/nginx/https.conf`。
- `https.conf` 将 80 的 HTTP 请求 301 跳转到 HTTPS，TLS 仅启用 1.2/1.3，添加 HSTS，并把 `/api/` 代理到 `http://backend:8080`、设置 `X-Forwarded-Proto https`。
- 证书域名/过期时间由运维另行管理；当前仓库不含真实证书，也未执行 TLS 握手或浏览器 HTTPS 实测。

## 备份

```bash
# 手动执行一次；可在任意目录调用
./deploy/backup.sh

# 每天 02:00 自动执行（仓库路径按实际部署位置替换）
0 2 * * * /opt/spm8/deploy/backup.sh >> /var/log/spm8-backup.log 2>&1
```

- 脚本先 `docker compose stop backend` 停止写入，再用 `tar` 归档宿主机 `data/` 与 `uploads/` 到 `deploy/backups/spm-backup-YYYYMMDD-HHMMSS.tgz`，随后启动后端；`trap` 保证归档失败时也会尝试恢复后端。停止期间前端仍在运行但 `/api/` 暂时 502，建议安排在低峰期。
- 归档包含 H2 文件与上传目录，不包含 `deploy/.env`、证书和镜像；密钥、证书与 `.env` 应另用安全配置备份保管。
- 脚本用 `find ... -mtime +13 -delete` 清理旧归档，实际保留约最近 14 天的每日备份；需要异地留存时由运维另行复制归档。
- 恢复演练前先手工执行一次备份，确保当前数据可回退；演练结果需记录到验收文档。

## 恢复

```bash
# 先把当前数据再备份一次；恢复会删除当前 data/ 与 uploads/
./deploy/backup.sh
CONFIRM_RESTORE=YES ./deploy/restore.sh deploy/backups/spm-backup-YYYYMMDD-HHMMSS.tgz
```

- 未设置 `CONFIRM_RESTORE=YES` 时脚本拒绝执行；参数必须是存在的 `.tgz`，脚本先校验归档可读。
- 恢复流程：停止 `backend` 容器 → 删除宿主机 `data/`、`uploads/` → 按原目录结构解压归档 → 启动 `backend`。恢复后按 HTTP 预部署的验证步骤检查健康接口与演示账号登录。
- `restore.sh` 只操作 `docker-compose.yml` 中的 `backend` 服务并直接替换宿主机绑定目录，不重建镜像；恢复窗口内前端可能出现短暂 502。

## 已知限制与验证边界

- **未实测项**：当前开发机 Docker daemon 未启动，未执行 `docker build`、`docker compose up`、容器健康检查、HTTPS 握手、真实 `backup.sh`/`restore.sh` 演练；只做了 Compose 配置合并与 Shell 语法静态校验。执行 `config` 校验时需先存在 `deploy/.env`（可临时由 `.env.example` 复制，校验后删除）。Linux 服务器上的目录属主、端口占用、镜像拉取与证书路径需预部署时逐项验证。
- **生产账号缺口**：`SPRING_PROFILES_ACTIVE=prod` 时不加载 V2/V3 演示种子，当前也没有正式教师/管理员初始化脚本；生产启用前需补充安全初始化流程，不能把默认演示口令用于公网。
- **M2 依赖**：后端镜像当前只含 JRE 与 `curl`，不含 LibreOffice；1.3.2 资源上传/分片/下载已使用 `uploads/` 持久化卷。1.3.4 文件转换/在线预览已在应用代码实现（真实 LibreOffice 与 HTTP 端到端本地通过），但镜像未安装 LibreOffice/中文字体、Compose 未挂载预览缓存/工作目录，因此容器内 Office 预览尚不可用；这是部署验收前必须补齐的项目。预览缓存可运维清理并按需重转，任务状态在内存中、重启后不保留。
- **安全约束**：HTTPS 仅在提供有效证书后启用；`.env`、`deploy/certs/`、`deploy/backups/` 均不入库，提交前用 `git status --ignored` 复核；日志不打印密码或完整令牌；Actuator 仅在后端内网访问且不展示健康明细。
- **降级路径**：若部署机无法使用 Docker，经组会同意可降级为 Nginx + 可执行 JAR + 内嵌 H2 的裸机部署，应用架构与数据目录约定不变。

完整技术依据见[项目启动会纪要暨技术路线决议 v1.3 修订稿](<../deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)（已发布基线为 v1.2）。
