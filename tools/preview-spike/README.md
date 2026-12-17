# D4 资源预览技术预研复现工具

本目录只用于 **D4 技术预研**，不是 M1 业务代码，也没有接入后端运行链路。
技术结论与实测数据见 [D4-LibreOffice预览预研.md](../../docs/research/D4-LibreOffice预览预研.md)。

## 目录

| 路径 | 用途 |
|:---|:---|
| `generate_samples.py` | 用 python-docx / python-pptx 确定性重建小型 Word、PowerPoint、Markdown 与故意失败的样例；指定 `--legacy` 时调用本机 LibreOffice 从现代格式导出 `.doc` / `.ppt` |
| `run_spike.py` | 以参数数组启动 headless LibreOffice，逐份实测转换、首轮/重复轮耗时、PDF 校验、字体与渲染；还测试失败输入、输出目录、同名覆盖、并发、超时与进程清理 |
| `requirements.txt` | 生成与校验所需 Python 包版本（主机已有 HTML/PDF 等其它包不用于业务代码） |
| `samples/` | 可提交的小样例（含两个零字节失败样例）；不含生成的 PDF、LibreOffice 配置或安装目录 |

## 复现

在仓库根目录，使用已安装 `requirements.txt` 依赖的 Python（本机实测为随运行时提供的 Python 3.12.14）：

```powershell
# 1. 可选：重建输入。--legacy 会覆盖由脚本生成的 .doc/.ppt，仅在本项目样例目录写入。
python tools/preview-spike/generate_samples.py --legacy `
  --soffice "$env:LOCALAPPDATA\spm-d4\LibreOfficePortable-26.2.4\App\libreoffice\program\soffice.com"

# 2. 真实转换、失败与并发实验；所有 PDF、PNG、日志、隔离配置只写 .tmp/。
python tools/preview-spike/run_spike.py `
  --soffice "$env:LOCALAPPDATA\spm-d4\LibreOfficePortable-26.2.4\App\libreoffice\program\soffice.com" `
  --work-dir .tmp/preview-spike/reproduce
```

若已设置 `SPM_SOFFICE` 或 LibreOffice 位于默认位置/已安装路径，可省略 `--soffice`；也支持 PATH 上的 `soffice` / `libreoffice`。`--work-dir` 必须是空或不存在的目录，脚本不会删除上一次运行的成果。运行完成后看 `<work-dir>/results.json`；`rendered/<label>/page-*.png` 用于人工检查版式，`logs/` 保留每次命令的原始标准输出/错误。脚本结束时清理它创建的 `profiles/`，不按进程名误杀其它 LibreOffice 实例。

## 实测环境说明

- 本机原先没有已安装的 `soffice.exe`，且当前会话不是管理员，无法完成 26.8.3 MSI 的常规安装。实际验证使用的是 TDF 官方镜像的 **LibreOffice Portable Stable 26.2.4**（PortableApps 打包，SHA-256 `4BDE93374AEF4409243505B20D16561A4628AC7591457DD01FC6E1CCF571BA65`），解压到 ASCII-only 的 per-user 路径 `%LOCALAPPDATA%\spm-d4\LibreOfficePortable-26.2.4` 后直接调用其 `App\libreoffice\program\soffice.com`。版本输出 `LibreOffice 26.2.4.2 0229ac93fcf0d7cbc6376066c6f35021cef002dc`。
- **不要把 LibreOffice 安装到本仓库路径**：本工作区根目录含中文，Portable 版本官方说明非 ASCII 安装路径可能运行异常；所以本工具只把 `.cache/tools` 作为可选查找位置，本机实际安装和缓存安装包均不进入交付。
- 生成 `.docx`/`.pptx` 的插图需要 Windows CJK 字体（脚本优先找 `%WINDIR%\Fonts\msyh.ttc` / `msyhbd.ttc`，Linux 可放 Noto CJK）；实际转换的样例已生成在 `samples/`，只复跑 `run_spike.py` 不需要 Pillow 绘制字体。
- 可选安装 Poppler（`pdffonts`、`pdftoppm`）以得到字体清单与 PNG 渲染；缺失时脚本仍会记录 pypdf 文本/页数等核心数据，但不生成截图。
- `sample-assets/`、`final-run*/`、`*.pdf`、日志等均为本地 `.tmp/` 临时证据，不属于 Git 交付；仓库仅保留脚本和生成的小样例。

## 故意保留的失败输入

`samples/failures/` 的 `empty.docx`、`empty.pptx`、`corrupt_truncated.docx`、`plain_text_as.docx`、`image_as.pptx` 以及 Markdown 中的原始 `<script>` / `onerror` 片段均为**故意负数样例**，不得放入生产上传目录或直接渲染。实测发现的 LibreOffice 宽松格式探测行为及网关侧必须采取的校验见预研报告。
