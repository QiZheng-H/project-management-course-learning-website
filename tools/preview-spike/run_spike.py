#!/usr/bin/env python3
"""Reproducible D4 LibreOffice preview spike.

Runs real headless conversions through an argument vector (never a shell),
measures first/repeat conversions, validates PDFs with pypdf, records embedded
fonts when Poppler's ``pdffonts`` is available, exercises failure scenarios,
overwrite/collision, concurrent jobs and timeout/tree cleanup.  Outputs live
under ``.tmp/`` (or --work-dir); only the small inputs under samples/ belong in
Git.

Requires: pypdf, python-docx (for the collision fixture), Pillow-generated
samples already committed.  Optional: pdffonts/pdftoppm from Poppler for font
inspection and PNG renders.  Use ``generate_samples.py --legacy`` first.
"""
from __future__ import annotations

import argparse
import concurrent.futures
import csv
import hashlib
import io
import json
import locale
import os
import re
import shutil
import signal
import subprocess
import sys
import time
import uuid
import zipfile
from datetime import datetime
from pathlib import Path

from docx import Document
from pypdf import PdfReader

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
SAMPLES = HERE / "samples"
DOC_KEYWORDS = [
    "软件项目管理课程导学",
    "本讲义用于验证",
    "理解软件项目从启动",
    "执行与监控",
    "合计：课程实验学时",
    "文本框",
    "下载原文件只能作为故障期间",
    "第 1 页 / 共 3 页",
    "第 3 页 / 共 3 页",
    "软件项目生命周期示意",
]
PPT_KEYWORDS = [
    "资源在线预览技术预研",
    "课程目标与范围",
    "掌握范围、进度、成本与质量的平衡",
    "CPI = EV ÷ AC",
    "五个阶段的计划与实际工时（人时）",
    "阶段工时对照（单位：人时）",
    "资源在线预览技术路线",
    "Markdown",
    "风险、边界与课堂讨论",
    "下载不等于",
]
SAMPLE_SPECS = [
    {"id": "word_docx_modern", "rel": "word/spm_course_comprehensive.docx", "keywords": DOC_KEYWORDS, "kind": "modern", "tier": "Word"},
    {"id": "ppt_pptx_modern", "rel": "slides/spm_course_deck.pptx", "keywords": PPT_KEYWORDS, "kind": "modern", "tier": "PowerPoint"},
    {"id": "ppt_pptx_advanced", "rel": "slides/spm_advanced_risks.pptx", "keywords": PPT_KEYWORDS, "kind": "advanced", "tier": "PowerPoint"},
    {"id": "word_doc_legacy", "rel": "word/spm_course_comprehensive.doc", "keywords": DOC_KEYWORDS, "kind": "legacy", "tier": "Word"},
    {"id": "ppt_ppt_legacy", "rel": "slides/spm_course_deck.ppt", "keywords": PPT_KEYWORDS, "kind": "legacy", "tier": "PowerPoint"},
]


def now_iso() -> str:
    return datetime.now().astimezone().isoformat(timespec="seconds")


def decode_bytes(data: bytes) -> str:
    if not data:
        return ""
    for encoding in ("utf-8", locale.getpreferredencoding(False), "mbcs"):
        try:
            return data.decode(encoding)
        except (UnicodeDecodeError, LookupError):
            continue
    return data.decode("utf-8", errors="replace")


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    return sha256_bytes(path.read_bytes())


def normalize_text(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip()


def auto_soffice() -> Path | None:
    candidates: list[Path] = []
    if os.environ.get("SPM_SOFFICE"):
        candidates.append(Path(os.environ["SPM_SOFFICE"]))
    local_app_data = os.environ.get("LOCALAPPDATA")
    if local_app_data:
        portable = Path(local_app_data) / "spm-d4" / "LibreOfficePortable-26.2.4" / "App" / "libreoffice" / "program"
        candidates.extend([portable / "soffice.com", portable / "soffice.exe"])
    candidates.extend([
        ROOT / ".cache" / "tools" / "LibreOfficePortable-26.2.4" / "App" / "libreoffice" / "program" / "soffice.com",
        Path("C:/Program Files/LibreOffice/program/soffice.com"),
        Path("C:/Program Files/LibreOffice/program/soffice.exe"),
        Path("C:/Program Files (x86)/LibreOffice/program/soffice.exe"),
    ])
    for candidate in candidates:
        if candidate.is_file():
            return candidate
    found = shutil.which("soffice") or shutil.which("libreoffice")
    return Path(found) if found else None


def windows_soffice_processes() -> list[dict]:
    if os.name != "nt":
        return []
    completed = subprocess.run(["tasklist", "/FO", "CSV", "/NH"], capture_output=True, timeout=15)
    found: list[dict] = []
    for row in csv.reader(io.StringIO(decode_bytes(completed.stdout))):
        if row and row[0].lower() in {"soffice.bin", "soffice.exe", "soffice.com", "soffice_safe.exe"}:
            item = {"name": row[0]}
            if len(row) > 1 and row[1].isdigit():
                item["pid"] = int(row[1])
            found.append(item)
    return found


def current_user_sid() -> str:
    output = subprocess.check_output(["whoami", "/user", "/fo", "csv", "/nh"])
    match = re.search(rb"S-1-5-[0-9-]+", output)
    if not match:
        raise RuntimeError("Cannot determine current Windows SID for ACL test")
    return match.group(0).decode("ascii")


def kill_tree(proc: subprocess.Popen) -> dict:
    info: dict = {}
    if proc.poll() is not None:
        info["alreadyExited"] = True
        return info
    if os.name == "nt":
        command = ["taskkill", "/PID", str(proc.pid), "/T", "/F"]
        info["method"] = "taskkill /PID <pid> /T /F"
        info["cleanupCommandDisplay"] = f"taskkill /PID {proc.pid} /T /F"
        completed = subprocess.run(command, capture_output=True, timeout=30)
        info["returnCode"] = completed.returncode
        info["stdout"] = decode_bytes(completed.stdout).strip()
        info["stderr"] = decode_bytes(completed.stderr).strip()
    else:
        info["method"] = "killpg(SIGKILL)"
        try:
            os.killpg(os.getpgid(proc.pid), signal.SIGKILL)
            info["returnCode"] = 0
        except ProcessLookupError:
            info["returnCode"] = 0
    try:
        proc.wait(timeout=15)
    except subprocess.TimeoutExpired:
        proc.kill()
        proc.wait(timeout=10)
        info["fallbackProcKill"] = True
    return info


def convert_once(ctx: dict, label: str, source: Path, outdir: Path, timeout: float, *, create_outdir: bool = True) -> dict:
    if create_outdir:
        outdir.mkdir(parents=True, exist_ok=True)
    safe = re.sub(r"[^A-Za-z0-9_.-]+", "-", label)
    profile = ctx["profiles"] / f"{safe}-{uuid.uuid4().hex[:6]}"
    profile.parent.mkdir(parents=True, exist_ok=True)
    stdout_path = ctx["logs"] / f"{safe}.stdout.log"
    stderr_path = ctx["logs"] / f"{safe}.stderr.log"
    argv = [
        str(ctx["soffice"]),
        "--headless",
        "--nologo",
        "--nodefault",
        "--nofirststartwizard",
        f"-env:UserInstallation={profile.resolve().as_uri()}",
        "--convert-to",
        "pdf",
        "--outdir",
        str(outdir),
        str(source),
    ]
    creationflags = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0
    started = time.perf_counter()
    with open(stdout_path, "wb") as stdout_file, open(stderr_path, "wb") as stderr_file:
        proc = subprocess.Popen(argv, stdout=stdout_file, stderr=stderr_file, creationflags=creationflags)
    ctx["active"].append(proc)
    timed_out = False
    kill_info = None
    try:
        proc.wait(timeout=timeout)
    except subprocess.TimeoutExpired:
        timed_out = True
        kill_info = kill_tree(proc)
    finally:
        elapsed_ms = round((time.perf_counter() - started) * 1000, 1)
        if proc in ctx["active"]:
            ctx["active"].remove(proc)
    result = {
        "label": label,
        "pid": proc.pid,
        "argv": argv,
        "timeoutSeconds": timeout,
        "elapsedMs": elapsed_ms,
        "timedOut": timed_out,
        "exitCode": proc.returncode,
        "stdoutLog": str(stdout_path.relative_to(ctx["work"])),
        "stderrLog": str(stderr_path.relative_to(ctx["work"])),
        "stdout": decode_bytes(stdout_path.read_bytes()).strip(),
        "stderr": decode_bytes(stderr_path.read_bytes()).strip(),
        "profileDir": str(profile),
    }
    if kill_info is not None:
        result["killInfo"] = kill_info
    return result


def pdf_font_names(pdf: Path, work: Path, label: str) -> dict | None:
    exe = shutil.which("pdffonts")
    if not exe:
        return None
    completed = subprocess.run([exe, str(pdf)], capture_output=True, timeout=30)
    raw = decode_bytes(completed.stdout)
    log_path = work / "fonts" / f"{label}.pdffonts.txt"
    log_path.parent.mkdir(parents=True, exist_ok=True)
    log_path.write_text(raw + decode_bytes(completed.stderr), encoding="utf-8")
    names: list[str] = []
    for line in raw.splitlines()[2:]:
        parts = line.split()
        if parts:
            names.append(parts[0])
    return {"exitCode": completed.returncode, "names": names, "log": str(log_path.relative_to(work))}


def analyze_pdf(ctx: dict, pdf: Path, *, label: str, expected_keywords: list[str] | None = None, forbidden: list[str] | None = None) -> dict | None:
    if not pdf.is_file():
        return None
    data = pdf.read_bytes()
    analysis: dict = {
        "path": str(pdf.relative_to(ctx["work"])),
        "sizeBytes": len(data),
        "sha256": sha256_bytes(data),
        "rawHeader": data[:8].decode("latin1"),
        "magicPercentPdf": data.startswith(b"%PDF-"),
    }
    try:
        reader = PdfReader(io.BytesIO(data), strict=False)
        analysis["pdfHeader"] = reader.pdf_header
        analysis["pageCount"] = len(reader.pages)
        page_texts = []
        for page in reader.pages:
            try:
                page_texts.append(page.extract_text() or "")
            except Exception as error:  # noqa: BLE001 - record parser failure as evidence
                page_texts.append("")
                analysis.setdefault("pageExtractionErrors", []).append(f"{type(error).__name__}: {error}")
        combined = "\n\f\n".join(page_texts)
        normalized = normalize_text(combined)
        analysis["extractedChars"] = len(combined)
        analysis["pageChars"] = [len(t) for t in page_texts]
        extracted_dir = ctx["work"] / "extracted"
        extracted_dir.mkdir(parents=True, exist_ok=True)
        extracted_path = extracted_dir / f"{label}.txt"
        analysis["textFile"] = str(extracted_path.relative_to(ctx["work"]))
        extracted_path.write_text(combined, encoding="utf-8")
        if expected_keywords is not None:
            analysis["expectedKeywordCount"] = len(expected_keywords)
            analysis["keywordsFound"] = [key for key in expected_keywords if normalize_text(key) in normalized]
            analysis["keywordsMissing"] = [key for key in expected_keywords if normalize_text(key) not in normalized]
        if forbidden is not None:
            analysis["forbiddenPresent"] = [key for key in forbidden if key in combined]
        analysis["formulaTokens"] = {token: bool(re.search(rf"\b{re.escape(token)}\b", combined)) for token in ("CPI", "SPI")}
        analysis["headingExactOrder"] = "课程目标与范围" in normalized if expected_keywords == DOC_KEYWORDS else None
        if "ppt" in label:
            analysis["legacyRightStepDuplicateCount"] = page_texts[3].count("① 上传校验") if len(page_texts) > 3 else None
        fonts = pdf_font_names(pdf, ctx["work"], label)
        if fonts is not None:
            analysis["pdffonts"] = fonts
    except Exception as error:  # noqa: BLE001
        analysis["pdfParseError"] = f"{type(error).__name__}: {error}"
    return analysis


def render_pdf(ctx: dict, pdf: Path, label: str, dpi: int = 110) -> dict | None:
    exe = ctx.get("pdftoppm")
    if not exe or not pdf.is_file():
        return None
    target = ctx["render"] / label
    target.mkdir(parents=True, exist_ok=True)
    prefix = target / "page"
    completed = subprocess.run([exe, "-png", "-r", str(dpi), str(pdf), str(prefix)], capture_output=True, timeout=120)
    files = sorted(target.glob("page-*.png"), key=lambda p: int(re.search(r"-(\d+)\.png$", p.name).group(1)) if re.search(r"-(\d+)\.png$", p.name) else 0)
    return {
        "exitCode": completed.returncode,
        "dpi": dpi,
        "files": [str(p.relative_to(ctx["work"])) for p in files],
        "stderr": decode_bytes(completed.stderr).strip(),
    }


def list_dir_files(directory: Path) -> list[dict]:
    if not directory.exists():
        return []
    result = []
    for item in sorted(directory.iterdir(), key=lambda p: p.name):
        if item.is_file():
            result.append({"name": item.name, "bytes": item.stat().st_size})
    return result


def public_run(run: dict) -> dict:
    return dict(run)


def run_sample_round(ctx: dict, spec: dict, round_name: str) -> dict:
    source = ctx["samples"] / spec["rel"]
    label = f"{spec['id']}-{round_name}"
    outdir = ctx["work"] / "conversions" / spec["id"] / round_name
    run = convert_once(ctx, label, source, outdir, ctx["timeout"])
    pdf = outdir / (source.stem + ".pdf")
    forbidden = ["SRC_NOTES_SENTINEL_D4", "SRC_COMMENT_SENTINEL_D4"]
    info = analyze_pdf(ctx, pdf, label=label, expected_keywords=spec["keywords"], forbidden=forbidden)
    rendered = render_pdf(ctx, pdf, label) if round_name == "first" and info else None
    return {"run": public_run(run), "pdf": info, "render": rendered, "outputFiles": list_dir_files(outdir)}


def record_simple_failure(ctx: dict, label: str, source: Path, outdir: Path, timeout: float = 25, *, create_outdir: bool = True) -> dict:
    run = convert_once(ctx, label, source, outdir, timeout, create_outdir=create_outdir)
    files: list[dict] = []
    listing_error = None
    if outdir.exists():
        try:
            files = list_dir_files(outdir)
        except OSError as error:
            # A directory can be visible yet refuse enumeration while the temporary deny ACE is active.
            listing_error = f"{type(error).__name__}: {error}"
    outputs = []
    for item in files:
        if item["name"].lower().endswith(".pdf"):
            inferred_label = label + "-output"
            outputs.append(analyze_pdf(ctx, outdir / item["name"], label=inferred_label))
    record = {
        "run": public_run(run),
        "outdir": str(outdir.relative_to(ctx["work"])) if outdir.is_relative_to(ctx["work"]) else str(outdir),
        "outdirExistsAfter": outdir.exists(),
        "outputFiles": files,
        "pdfOutputs": [item for item in outputs if item],
    }
    if listing_error is not None:
        record["outdirListingErrorWhileRestricted"] = listing_error
    return record


def main() -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
        sys.stderr.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--soffice", type=Path, default=None)
    parser.add_argument("--samples", type=Path, default=SAMPLES)
    parser.add_argument("--work-dir", type=Path, default=None)
    parser.add_argument("--timeout", type=float, default=60.0)
    parser.add_argument("--skip-render", action="store_true")
    parser.add_argument("--skip-timeout-cleanup-test", action="store_true")
    args = parser.parse_args()

    started_wall = time.perf_counter()
    soffice = (args.soffice or auto_soffice())
    if soffice is None or not soffice.is_file():
        print("LibreOffice not found; pass --soffice or set SPM_SOFFICE", file=sys.stderr)
        return 2
    samples = args.samples.resolve()
    missing = [spec["rel"] for spec in SAMPLE_SPECS if not (samples / spec["rel"]).is_file()]
    missing += [f"failures/{name}" for name in ("empty.docx", "empty.pptx", "corrupt_truncated.docx", "plain_text_as.docx", "image_as.pptx") if not (samples / "failures" / name).is_file()]
    if missing:
        print("Missing generated samples: " + ", ".join(missing) + "; run generate_samples.py --legacy first", file=sys.stderr)
        return 2
    if args.work_dir is None:
        work = ROOT / ".tmp" / "preview-spike" / ("run-" + datetime.now().strftime("%Y%m%d-%H%M%S"))
    else:
        work = args.work_dir.resolve()
    if work.exists() and any(work.iterdir()):
        print(f"Refusing to reuse non-empty work dir: {work}", file=sys.stderr)
        return 2
    work.mkdir(parents=True, exist_ok=True)
    ctx = {
        "work": work,
        "samples": samples,
        "soffice": soffice.resolve(),
        "profiles": work / "profiles",
        "logs": work / "logs",
        "render": work / "rendered",
        "timeout": args.timeout,
        "active": [],
        "pdftoppm": None if args.skip_render else shutil.which("pdftoppm"),
    }
    ctx["logs"].mkdir(parents=True, exist_ok=True)
    ctx["profiles"].mkdir(parents=True, exist_ok=True)
    version_proc = subprocess.run([str(ctx["soffice"]), "--version"], capture_output=True, timeout=30)
    version_text = decode_bytes(version_proc.stdout).strip()
    results: dict = {
        "spike": "D4 LibreOffice preview technical spike",
        "startedAt": now_iso(),
        "status": "RUNNING",
        "environment": {
            "os": {"system": os.name, "platform": sys.platform, "release": os.uname().release if hasattr(os, "uname") else None},
            "windows": list(__import__("platform").win32_ver()),
            "python": sys.version.split()[0],
            "pypdf": __import__("pypdf").__version__,
            "sofficePath": str(ctx["soffice"]),
            "sofficeVersionRaw": version_text,
            "sofficeVersionExitCode": version_proc.returncode,
            "sofficeVersionStderr": decode_bytes(version_proc.stderr).strip(),
            "pdftoppm": ctx["pdftoppm"],
            "pdffonts": shutil.which("pdffonts"),
            "sofficeProcessesAtStart": windows_soffice_processes(),
            "fontsOnHost": {name: (Path(os.environ.get("WINDIR", "C:/Windows")) / "Fonts" / name).is_file() for name in ("simsun.ttc", "simhei.ttf", "msyh.ttc", "msyhbd.ttc", "times.ttf", "arial.ttf")},
        },
        "samples": {},
        "failureScenarios": [],
        "robustness": {},
    }
    exit_code = 1
    try:
        for spec in SAMPLE_SPECS:
            source = samples / spec["rel"]
            print(f"[sample] {spec['id']} first + repeat ...", flush=True)
            item = {
                "relativePath": spec["rel"],
                "bytes": source.stat().st_size,
                "sha256": sha256_file(source),
                "kind": spec["kind"],
                "tier": spec["tier"],
                "expectedKeywords": spec["keywords"],
            }
            item["first"] = run_sample_round(ctx, spec, "first")
            item["repeat"] = run_sample_round(ctx, spec, "repeat")
            if item["first"]["pdf"] and item["repeat"]["pdf"]:
                first_text = (work / item["first"]["pdf"]["textFile"]).read_text(encoding="utf-8")
                repeat_text = (work / item["repeat"]["pdf"]["textFile"]).read_text(encoding="utf-8")
                item["repeatHasSameExtractedText"] = first_text == repeat_text
            if spec["kind"] in {"modern", "advanced"}:
                with zipfile.ZipFile(source) as archive:
                    names = archive.namelist()
                    if source.suffix == ".pptx":
                        item["sourceFeatures"] = {
                            "notesSentinel": any(b"SRC_NOTES_SENTINEL_D4" in archive.read(name) for name in names if name.startswith("ppt/notesSlides/notesSlide") and name.endswith(".xml")),
                            "commentPart": "ppt/comments/comment1.xml" in names and b"SRC_COMMENT_SENTINEL_D4" in archive.read("ppt/comments/comment1.xml"),
                            "animationTiming": "ppt/slides/slide2.xml" in names and b"clickEffect" in archive.read("ppt/slides/slide2.xml"),
                        }
                    else:
                        item["sourceFeatures"] = {"hasVmlTextbox": b"<w:pict" in archive.read("word/document.xml"), "hasOmml": b"oMathPara" in archive.read("word/document.xml")}
            results["samples"][spec["id"]] = item
            first = item["first"]
            pdf = first["pdf"] or {}
            print(f"  exit={first['run']['exitCode']} ms={first['run']['elapsedMs']} pages={pdf.get('pageCount')} bytes={pdf.get('sizeBytes')} missing={pdf.get('keywordsMissing')}", flush=True)

        # ---- Expected failure inputs and output-path failure modes ----------------
        print("[failure] invalid inputs and output directories ...", flush=True)
        fail_source = samples / "word" / "spm_course_comprehensive.docx"
        invalid_cases = [
            ("missing_input", work / "does-not-exist" / "missing-does-not-exist.docx", True),
            ("corrupt_truncated_docx", samples / "failures" / "corrupt_truncated.docx", True),
            ("empty_docx", samples / "failures" / "empty.docx", True),
            ("empty_pptx", samples / "failures" / "empty.pptx", True),
            ("plain_text_as_docx", samples / "failures" / "plain_text_as.docx", True),
            ("image_as_pptx", samples / "failures" / "image_as.pptx", True),
        ]
        for label, source, create in invalid_cases:
            item = record_simple_failure(ctx, "fail-" + label, source, work / "failures" / label / "out", timeout=min(25.0, args.timeout), create_outdir=create)
            item["scenario"] = label
            item["sourceExists"] = source.exists()
            results["failureScenarios"].append(item)
            print(f"  {label}: exit={item['run']['exitCode']} timedOut={item['run']['timedOut']} files={item['outputFiles']}", flush=True)

        nonexistent_out = work / "failures" / "output_dir_missing" / "not-created"
        item = record_simple_failure(ctx, "fail-output-dir-missing", fail_source, nonexistent_out, timeout=min(25.0, args.timeout), create_outdir=False)
        item["scenario"] = "output_dir_missing"
        results["failureScenarios"].append(item)
        print(f"  output_dir_missing: exit={item['run']['exitCode']} outdirCreated={item['outdirExistsAfter']} files={item['outputFiles']}", flush=True)

        # A real read-only directory for the current user, implemented with a temporary explicit deny ACE.
        acl_out = work / "failures" / "output_dir_unwritable" / "out"
        acl_out.mkdir(parents=True, exist_ok=False)
        sid = current_user_sid()
        deny_result = subprocess.run(["icacls", str(acl_out), "/deny", f"*{sid}:(OI)(CI)(W)"], capture_output=True, timeout=30)
        acl_record: dict = {"scenario": "output_dir_unwritable", "sid": sid, "denyExitCode": deny_result.returncode}
        probe = acl_out / "write-probe-before.txt"
        try:
            if deny_result.returncode != 0:
                raise RuntimeError("Could not apply temporary deny ACE: " + decode_bytes(deny_result.stdout + deny_result.stderr))
            try:
                probe.write_text("must fail", encoding="utf-8")
                acl_record["writeBlockedBefore"] = False
                probe.unlink(missing_ok=True)
            except PermissionError:
                acl_record["writeBlockedBefore"] = True
            acl_record.update(record_simple_failure(ctx, "fail-output-dir-unwritable", fail_source, acl_out, timeout=min(25.0, args.timeout), create_outdir=False))
        finally:
            restore = subprocess.run(["icacls", str(acl_out), "/remove:d", f"*{sid}"], capture_output=True, timeout=30)
            acl_record["restoreExitCode"] = restore.returncode
            try:
                restored_probe = acl_out / "write-probe-after-restore.txt"
                restored_probe.write_text("restored", encoding="utf-8")
                restored_probe.unlink()
                acl_record["writeWorksAfterRestore"] = True
            except OSError:
                acl_record["writeWorksAfterRestore"] = False
            results["failureScenarios"].append(acl_record)
        print(f"  output_dir_unwritable: blocked={acl_record.get('writeBlockedBefore')} exit={acl_record.get('run', {}).get('exitCode')} restore={acl_record.get('restoreExitCode')}", flush=True)

        # ---- Repeat conversion into the same directory: overwrite or refuse? -------
        print("[robustness] overwrite and name collision ...", flush=True)
        repeat_out = work / "robustness" / "repeat-same-outdir"
        r1 = convert_once(ctx, "repeat-same-first", fail_source, repeat_out, args.timeout)
        target_pdf = repeat_out / (fail_source.stem + ".pdf")
        stat1 = {"exists": target_pdf.is_file(), "mtimeNs": target_pdf.stat().st_mtime_ns if target_pdf.is_file() else None, "sha256": sha256_file(target_pdf) if target_pdf.is_file() else None}
        time.sleep(0.15)
        r2 = convert_once(ctx, "repeat-same-second", fail_source, repeat_out, args.timeout)
        stat2 = {"exists": target_pdf.is_file(), "mtimeNs": target_pdf.stat().st_mtime_ns if target_pdf.is_file() else None, "sha256": sha256_file(target_pdf) if target_pdf.is_file() else None}
        results["robustness"]["repeatSameOutdir"] = {"first": public_run(r1), "second": public_run(r2), "afterFirst": stat1, "afterSecond": stat2, "mtimeChanged": stat1["mtimeNs"] != stat2["mtimeNs"], "sameHash": stat1["sha256"] == stat2["sha256"], "files": list_dir_files(repeat_out)}
        print(f"  repeat same outdir: exits={r1['exitCode']},{r2['exitCode']} mtimeChanged={stat1['mtimeNs'] != stat2['mtimeNs']} sameHash={stat1['sha256'] == stat2['sha256']}", flush=True)

        collision_root = work / "robustness" / "same-basename"
        src_a, src_b = collision_root / "src-a", collision_root / "src-b"
        src_a.mkdir(parents=True)
        src_b.mkdir(parents=True)
        common_name = "同名 课程样例.docx"
        shutil.copy2(fail_source, src_a / common_name)
        second_doc = Document()
        second_doc.add_heading("同名文件覆盖测试 B 版本", level=1)
        second_doc.add_paragraph("这是内容不同的第二个 DOCX，与第一个文件同名。输出 PDF 若只保留一份，必须明确覆盖策略。")
        second_doc.save(src_b / common_name)
        temp_b_out = collision_root / "baseline-b-out"
        rb = convert_once(ctx, "collision-baseline-b", src_b / common_name, temp_b_out, args.timeout)
        pdf_b_baseline = temp_b_out / "同名 课程样例.pdf"
        baseline_b_info = analyze_pdf(ctx, pdf_b_baseline, label="collision-baseline-b-pdf")
        shared = collision_root / "shared-out"
        ra = convert_once(ctx, "collision-first-a", src_a / common_name, shared, args.timeout)
        pdf_shared = shared / "同名 课程样例.pdf"
        info_a = analyze_pdf(ctx, pdf_shared, label="collision-after-a") if pdf_shared.is_file() else None
        after_a = {
            "files": list_dir_files(shared),
            "sha256": sha256_file(pdf_shared) if pdf_shared.is_file() else None,
            "bytes": pdf_shared.stat().st_size if pdf_shared.is_file() else None,
            "containsBMarker": bool(info_a and "这是内容不同的第二个 DOCX" in (work / info_a["textFile"]).read_text(encoding="utf-8")),
            "pages": info_a.get("pageCount") if info_a else None,
        }
        time.sleep(0.15)
        rb2 = convert_once(ctx, "collision-second-b", src_b / common_name, shared, args.timeout)
        info_b = analyze_pdf(ctx, pdf_shared, label="collision-after-b") if pdf_shared.is_file() else None
        after_b_text = (work / info_b["textFile"]).read_text(encoding="utf-8") if info_b else ""
        after_b = {
            "files": list_dir_files(shared),
            "sha256": sha256_file(pdf_shared) if pdf_shared.is_file() else None,
            "bytes": pdf_shared.stat().st_size if pdf_shared.is_file() else None,
            "containsBMarker": "这是内容不同的第二个 DOCX" in after_b_text,
            "pages": info_b.get("pageCount") if info_b else None,
        }
        baseline_b_text = (work / baseline_b_info["textFile"]).read_text(encoding="utf-8") if baseline_b_info else ""
        results["robustness"]["sameBasenameDifferentContent"] = {
            "sharedBasename": common_name,
            "sourceASha256": sha256_file(src_a / common_name),
            "sourceBSha256": sha256_file(src_b / common_name),
            "baselineBRun": public_run(rb),
            "baselineBPdfSha256": sha256_file(pdf_b_baseline) if pdf_b_baseline.is_file() else None,
            "baselineBContainsBMarker": "这是内容不同的第二个 DOCX" in baseline_b_text,
            "firstARun": public_run(ra),
            "afterA": after_a,
            "secondBRun": public_run(rb2),
            "afterB": after_b,
            "note": "PDF byte hashes differ across runs because the exporter metadata changes, so overwrite is judged by the final PDF's extracted content and page count/size.",
            "overwrittenBySameBasename": after_a["containsBMarker"] is False and after_b["containsBMarker"] is True and "这是内容不同的第二个 DOCX" in baseline_b_text and after_a["pages"] == 3 and after_b["pages"] == 1,
        }
        print(f"  same basename: exits={ra['exitCode']},{rb2['exitCode']} overwritten={results['robustness']['sameBasenameDifferentContent']['overwrittenBySameBasename']}", flush=True)

        # ---- Two concurrent conversions, each with its own output/profile --------
        print("[robustness] two concurrent jobs ...", flush=True)
        conc_root = work / "robustness" / "concurrent"
        word_source = samples / "word" / "spm_course_comprehensive.docx"
        ppt_source = samples / "slides" / "spm_course_deck.pptx"
        conc_wall_start = time.perf_counter()
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            future_word = pool.submit(convert_once, ctx, "concurrent-word", word_source, conc_root / "word", args.timeout)
            future_ppt = pool.submit(convert_once, ctx, "concurrent-ppt", ppt_source, conc_root / "ppt", args.timeout)
            p1 = future_word.result()
            p2 = future_ppt.result()
        conc_wall_ms = round((time.perf_counter() - conc_wall_start) * 1000, 1)
        word_pdf = analyze_pdf(ctx, conc_root / "word" / (word_source.stem + ".pdf"), label="concurrent-word", expected_keywords=DOC_KEYWORDS)
        ppt_pdf = analyze_pdf(ctx, conc_root / "ppt" / (ppt_source.stem + ".pdf"), label="concurrent-ppt", expected_keywords=PPT_KEYWORDS)
        results["robustness"]["concurrentTwoJobs"] = {
            "wallMs": conc_wall_ms,
            "sumOfIndividualElapsedMs": round(p1["elapsedMs"] + p2["elapsedMs"], 1),
            "overlapObserved": conc_wall_ms < (p1["elapsedMs"] + p2["elapsedMs"]),
            "word": {"run": public_run(p1), "pdf": word_pdf},
            "ppt": {"run": public_run(p2), "pdf": ppt_pdf},
            "bothExitZero": p1["exitCode"] == 0 and p2["exitCode"] == 0,
            "bothValidPdf": bool(word_pdf and word_pdf.get("magicPercentPdf") and word_pdf.get("pageCount", 0) > 0 and ppt_pdf and ppt_pdf.get("magicPercentPdf") and ppt_pdf.get("pageCount", 0) > 0),
        }
        print(f"  concurrent: wallMs={conc_wall_ms} individualMs={p1['elapsedMs']},{p2['elapsedMs']} exits={p1['exitCode']},{p2['exitCode']}", flush=True)

        # ---- Intentional very short timeout; clean up only the process tree we launched. ----
        if not args.skip_timeout_cleanup_test:
            print("[robustness] timeout + process-tree cleanup ...", flush=True)
            timeout_out = work / "robustness" / "timeout" / "out"
            timeout_seconds = 0.15
            timed = convert_once(ctx, "timeout-intentional", word_source, timeout_out, timeout_seconds)
            time.sleep(0.3)
            after = windows_soffice_processes()
            results["robustness"]["timeoutAndResidualProcesses"] = {
                "requestedTimeoutSeconds": timeout_seconds,
                "run": public_run(timed),
                "outputFiles": list_dir_files(timeout_out),
                "sofficeProcessesAfterCleanup": after,
                "residualProcessesObserved": len(after) > 0,
            }
            print(f"  timeout: timedOut={timed['timedOut']} exit={timed['exitCode']} residual={len(after)}", flush=True)

        results["status"] = "COMPLETE"
        results["completedAt"] = now_iso()
        results["wallMs"] = round((time.perf_counter() - started_wall) * 1000, 1)
        exit_code = 0
    except Exception as error:  # noqa: BLE001 - emit partial results and always clean our own processes
        import traceback
        traceback.print_exc()
        results["status"] = "ERROR"
        results["error"] = f"{type(error).__name__}: {error}"
    finally:
        # Kill only processes this script launched and still tracks.
        for proc in list(ctx["active"]):
            try:
                info = kill_tree(proc)
                results.setdefault("emergencyCleanup", []).append(info)
            except Exception as cleanup_error:  # noqa: BLE001
                results.setdefault("emergencyCleanupErrors", []).append(str(cleanup_error))
            finally:
                if proc in ctx["active"]:
                    ctx["active"].remove(proc)
        results["sofficeProcessesAtEnd"] = windows_soffice_processes()
        try:
            if ctx["profiles"].exists():
                shutil.rmtree(ctx["profiles"])
            results["profileDirectoryRemoved"] = not ctx["profiles"].exists()
        except Exception as profile_error:  # noqa: BLE001
            results["profileCleanupError"] = f"{type(profile_error).__name__}: {profile_error}"
        if "completedAt" not in results:
            results["completedAt"] = now_iso()
        results["wallSecondsIncludingCleanup"] = round(time.perf_counter() - started_wall, 1)
        results_path = work / "results.json"
        results_path.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"D4_SPIKE={results['status']} results={results_path}", flush=True)
    return exit_code


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except KeyboardInterrupt:
        raise SystemExit(130)
