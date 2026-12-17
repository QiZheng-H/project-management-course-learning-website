# deploy · 部署与运维

> **状态（D3）：仅提供本地开发用环境变量模板 `deploy/.env.example`。** 本地开发与演示无需 Docker，也不启动数据库容器；H2 2.x 随后端进程运行，Flyway 自动创建 `data/spm.mv.db`。**本轮未提供 `docker-compose.yml`、`nginx/`、后端 Dockerfile 或备份脚本**，完整容器化配置按技术路线在 W3 预部署阶段补齐，本轮不声称已验证容器部署。

## 职责

让 SPM 能在单台 Linux 服务器上可重复地部署、验证、备份和恢复。部署负责人：朱家琦；应用架构与配置由王浩天配合。D1—D3 只完成本地开发可用部分与配置约定。

## 目标部署形态（后续里程碑）

```text
浏览器 ──HTTPS──▶ Nginx :80/443（W3 提供）
                   ├─ /        → frontend 构建静态文件 dist/
                   └─ /api/**  → Spring Boot :8080（反向代理）
                                   ├─ H2 2.x 嵌入式文件库（随后端进程运行，无数据库容器、无端口）
                                   ├─ 持久化卷挂载数据目录（H2 文件 + 后续上传/缓存）
                                   └─ LibreOffice Headless（M2，Office 转 PDF）
```

- 架构仍是单机、单后端实例、一个构建产物、一个 H2 文件数据库；**禁止引入 MySQL 或任何外部数据库容器**，不使用 3306 端口。
- 未来容器化只编排 Nginx、Spring Boot 后端与持久化卷；H2 数据文件必须落在挂载卷（例如 `/app/data`，设置 `SPM_DB_PATH=/app/data/spm`），不能写在容器可写层。
- 多个后端副本同时打开同一个 H2 文件会损坏/锁库，因此不做多实例或集群。

## 文件状态

| 文件／目录 | 当前状态 | 说明 |
|:---|:---|:---|
| `.env.example` | **已提供（D3）** | 本地开发变量模板：JWT 密钥、有效期、H2 文件路径、H2 账号口令、存储路径占位；不含真实密钥 |
| `.env` | 本地生成、不入库 | 由 `.env.example` 复制而来，`.gitignore` 已忽略 `.env`、`.env.*`，仅放行 `.env.example`；**不要提交** |
| `docker-compose.yml` | 未提供（计划 W3） | 如后续提供，只包含 Nginx + 后端（内嵌 H2）+ 卷，绝不包含数据库容器 |
| `backend.Dockerfile` | 未提供（计划 W3—D4 后） | 构建/运行 Spring Boot；镜像包含 LibreOffice 等 M2 运行依赖时再验证 |
| `nginx/` | 未提供（计划 W3） | 静态资源、`/api` 反向代理、Gzip、HTTPS 模板 |
| `backup/` | 未提供（计划 W3） | H2 文件/`SCRIPT` 导出备份与上传目录归档、恢复脚本 |

> 本轮实际可运行路径是根 [README 快速开始](../README.md#快速开始)：JDK 17 + Node.js + `deploy/.env`，后端 `spring-boot:run` 与前端 `npm run dev`，不需要 Docker。

## 环境变量模板

| 变量 | 本地开发示例 | 说明 |
|:---|:---|:---|
| `SPM_JWT_SECRET` | `deploy/.env.example` 中的占位值 | HMAC-SHA256 签名密钥，**至少 32 字节**；部署前必须换成安全随机值，仓库不提交真实值 |
| `SPM_JWT_TTL_MINUTES` | `120` | JWT 有效分钟数，必须为正整数 |
| `SPM_DB_PATH` | `./data/spm` | H2 文件库基路径（实际生成 `spm.mv.db`）；相对路径由后端按**仓库根目录**解析；生产建议绝对路径或挂载卷路径 |
| `SPM_DB_USERNAME` | `spm_dev` | 本地 H2 连接账号，首次创建文件时生效，后续重启须保持一致 |
| `SPM_DB_PASSWORD` | `dev-only-change-this-password` | 本地 H2 口令占位；生产必须由部署环境注入独立强口令，不写入仓库 |
| `SPM_STORAGE_ROOT` | `./data/files` | M1/M2 本地文件存储预留目录，当前代码不执行上传；后续实现时使用并需备份 |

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
- `application-prod.yml` **不读取仓库内 `.env`**、不加载 `db/dev` 演示种子；生产启动必须显式激活 `prod` profile 并注入全部敏感变量。D3 未提供生产部署脚本或生产账号初始化。
- 测试 profile 使用独立内存 H2，不读取 `deploy/.env`，不触碰 `data/`。

## 运维要求（后续执行）

- 生产环境必须使用 HTTPS；H2 无独立端口，不暴露任何数据库端口；H2 数据目录与上传目录使用持久化卷。
- 密码、JWT 密钥、证书私钥只通过环境变量或未入库配置注入；`.env` 已被 `.gitignore` 忽略，提交前仍须用 `git status --ignored` 等复核。
- H2 数据文件与上传目录每日备份（`SCRIPT`/`BACKUP` 导出或停机复制一致性快照）；W3 先完成预部署，M2 前执行一次备份恢复演练并记录结果。
- 后端按单实例部署，禁止多个进程同时打开同一个 H2 文件；升级前先备份并停止写入。
- 生产日志不打印密码、完整令牌或数据库口令；Actuator 仅暴露 health/info，健康检查 `show-details: never`。
- 若部署机无法使用 Docker，经组会同意可降级为 Nginx + 可执行 JAR + 内嵌 H2 的裸机部署，应用架构不变。

完整技术依据见[项目启动会纪要暨技术路线决议 v1.2](<../deliverables/SPM-8/kickoff/SPM-8 项目启动会纪要暨技术路线决议.md>)。
