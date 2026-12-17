#!/usr/bin/env python3
"""Generate small, deterministic, synthetic samples for the D4 preview spike.

The modern Office samples are built with python-docx / python-pptx.  Legacy
``.doc`` / ``.ppt`` samples are exported from those modern samples by
LibreOffice when ``--legacy`` is supplied; this is recorded in the report so
the legacy evidence is not mistaken for a file authored by MS Office.

Requirements: python-docx, python-pptx, Pillow (see requirements.txt), plus
Windows CJK fonts for the embedded raster illustrations.  No generated PDFs
are written into the repository by this script.
"""

from __future__ import annotations

import argparse
import io
import json
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

from docx import Document
from docx.enum.table import WD_ALIGN_VERTICAL
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement, parse_xml
from docx.oxml.ns import nsdecls, qn
from docx.shared import Cm, Pt, RGBColor
from PIL import Image, ImageDraw, ImageFont
from pptx import Presentation
from pptx.chart.data import CategoryChartData
from pptx.dml.color import RGBColor as PptxRGBColor
from pptx.enum.chart import XL_CHART_TYPE, XL_LEGEND_POSITION
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR, PP_ALIGN
from pptx.oxml.ns import qn as pptx_qn
from pptx.util import Inches, Pt as PptxPt
from lxml import etree

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
DEFAULT_SAMPLES = HERE / "samples"
DEFAULT_WORK = ROOT / ".tmp" / "preview-spike" / "sample-assets"

SONG = "宋体"
YAHEI = "微软雅黑"
HEI = "黑体"


def first_existing(paths: list[Path]) -> Path:
    for path in paths:
        if path.is_file():
            return path
    raise FileNotFoundError("No CJK font found; tried: " + ", ".join(str(p) for p in paths))


def find_fonts() -> dict[str, Path]:
    windows = Path(os.environ.get("WINDIR", "C:/Windows")) / "Fonts"
    noto = Path("/usr/share/fonts/opentype/noto")
    return {
        "regular": first_existing([
            windows / "msyh.ttc",
            noto / "NotoSansCJK-Regular.ttc",
            Path("/usr/share/fonts/truetype/noto/NotoSansCJK-Regular.ttc"),
        ]),
        "bold": first_existing([
            windows / "msyhbd.ttc",
            windows / "msyh.ttc",
            noto / "NotoSansCJK-Bold.ttc",
            noto / "NotoSansCJK-Regular.ttc",
        ]),
    }


def font_pair(work: Path) -> dict[str, Path]:
    """Return real font files to embed in raster illustrations."""
    return find_fonts()


def make_roadmap_image(path: Path, fonts: dict[str, Path]) -> None:
    width, height = 1400, 540
    image = Image.new("RGB", (width, height), "#F7FAFD")
    draw = ImageDraw.Draw(image)
    title_font = ImageFont.truetype(str(fonts["bold"]), 46)
    step_font = ImageFont.truetype(str(fonts["bold"]), 34)
    small_font = ImageFont.truetype(str(fonts["regular"]), 21)
    caption_font = ImageFont.truetype(str(fonts["regular"]), 25)
    draw.text((50, 34), "软件项目生命周期与交付物", font=title_font, fill="#17365D")
    steps = [
        ("启动", "章程 · 干系人", "#2F5597"),
        ("计划", "范围 · 进度 · 成本", "#1F7A8C"),
        ("执行", "课程建设 · 团队协作", "#2E7D5B"),
        ("监控", "挣值 · 变更 · 质量", "#B26A00"),
        ("收尾", "验收 · 复盘 · 归档", "#7A4E9D"),
    ]
    left, top, gap, box_h = 45, 150, 32, 215
    box_w = (width - 2 * left - gap * (len(steps) - 1)) // len(steps)
    for index, (name, desc, color) in enumerate(steps):
        x = left + index * (box_w + gap)
        draw.rounded_rectangle((x, top, x + box_w, top + box_h), radius=22, fill=color)
        draw.text((x + box_w / 2, top + 45), name, font=step_font, fill="white", anchor="mm")
        # Split the descriptor at the middle dot so each line stays legible.
        parts = desc.split(" · ")
        for line_no, part in enumerate(parts):
            draw.text((x + box_w / 2, top + 110 + 32 * line_no), part, font=small_font, fill="#F4F8FD", anchor="mm")
        if index < len(steps) - 1:
            ax = x + box_w + 5
            ay = top + box_h // 2
            draw.polygon([(ax, ay - 11), (ax + gap - 10, ay), (ax, ay + 11)], fill="#6B7C93")
    draw.text((50, 422), "从启动到收尾：以可验证的交付物驱动课程项目，持续检查范围、进度、成本与质量。", font=caption_font, fill="#334E68")
    draw.line((50, 407, width - 50, 407), fill="#C9D8EC", width=2)
    image.save(path, format="PNG", optimize=True)


def make_pipeline_image(path: Path, fonts: dict[str, Path]) -> None:
    width, height = 1200, 650
    image = Image.new("RGB", (width, height), "#F3F8FF")
    draw = ImageDraw.Draw(image)
    title_font = ImageFont.truetype(str(fonts["bold"]), 43)
    box_title = ImageFont.truetype(str(fonts["bold"]), 31)
    box_small = ImageFont.truetype(str(fonts["regular"]), 23)
    note_font = ImageFont.truetype(str(fonts["regular"]), 24)
    draw.text((45, 37), "Office 资源在线预览链路", font=title_font, fill="#17365D")
    draw.text((45, 100), "隔离转换 · 静态 PDF · 浏览器展示", font=box_small, fill="#486581")
    boxes = [
        ("上传校验", "白名单 / 大小 / 哈希", "#2F5597"),
        ("LibreOffice", "Headless 独立配置", "#1F7A8C"),
        ("PDF 缓存", "临时文件 / 原子写入", "#2E7D5B"),
        ("pdf.js", "受控预览 PDF", "#6B4FA0"),
    ]
    left, top, gap, box_w, box_h = 40, 185, 28, 252, 205
    for index, (name, desc, color) in enumerate(boxes):
        x = left + index * (box_w + gap)
        draw.rounded_rectangle((x, top, x + box_w, top + box_h), radius=24, fill=color)
        draw.text((x + box_w / 2, top + 66), name, font=box_title, fill="white", anchor="mm")
        draw.text((x + box_w / 2, top + 132), desc, font=box_small, fill="#F2F8FF", anchor="mm")
        if index < len(boxes) - 1:
            ax = x + box_w + 4
            ay = top + box_h // 2
            draw.polygon([(ax, ay - 12), (ax + gap - 8, ay), (ax, ay + 12)], fill="#627D98")
    draw.rounded_rectangle((40, 468, width - 40, 568), radius=22, fill="#FFF4D6", outline="#E0A800", width=2)
    draw.text((width / 2, 499), "Markdown：markdown-it → DOMPurify → 安全 HTML", font=box_title, fill="#7A4B00", anchor="mm")
    draw.text((width / 2, 541), "（不走 LibreOffice，也不把 Markdown 转成 PDF）", font=note_font, fill="#7A4B00", anchor="mm")
    draw.text((45, 601), "SPM-8 · D4 技术预研合成插图，仅用于真实转换与渲染实验", font=note_font, fill="#627D98")
    image.save(path, format="PNG", optimize=True)


# ---------------------------------------------------------------------------
# WordprocessingML helpers
# ---------------------------------------------------------------------------


def set_word_run_font(run, east_asia: str, latin: str | None = None, size: float | None = None, bold: bool | None = None, color: str | None = None, italic: bool | None = None) -> None:
    latin_font = latin or east_asia
    run.font.name = latin_font
    rpr = run._element.get_or_add_rPr()
    rfonts = rpr.get_or_add_rFonts()
    rfonts.set(qn("w:ascii"), latin_font)
    rfonts.set(qn("w:hAnsi"), latin_font)
    rfonts.set(qn("w:eastAsia"), east_asia)
    rfonts.set(qn("w:cs"), latin_font)
    if size is not None:
        run.font.size = Pt(size)
    if bold is not None:
        run.bold = bold
    if italic is not None:
        run.italic = italic
    if color is not None:
        run.font.color.rgb = RGBColor.from_string(color)


def set_word_style_font(style, east_asia: str, latin: str, size: float, bold: bool = False, color: str | None = None) -> None:
    style.font.name = latin
    style.font.size = Pt(size)
    style.font.bold = bold
    if color:
        style.font.color.rgb = RGBColor.from_string(color)
    rpr = style.element.get_or_add_rPr()
    rfonts = rpr.get_or_add_rFonts()
    rfonts.set(qn("w:ascii"), latin)
    rfonts.set(qn("w:hAnsi"), latin)
    rfonts.set(qn("w:eastAsia"), east_asia)
    rfonts.set(qn("w:cs"), latin)


def shade_word_cell(cell, fill: str) -> None:
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = tc_pr.find(qn("w:shd"))
    if shd is None:
        shd = OxmlElement("w:shd")
        tc_pr.append(shd)
    shd.set(qn("w:fill"), fill)
    shd.set(qn("w:val"), "clear")


def set_word_cell_text(cell, text: str, *, bold: bool = False, color: str | None = None, size: float = 9.5, font: str = YAHEI, align=WD_ALIGN_PARAGRAPH.LEFT) -> None:
    cell.text = ""
    p = cell.paragraphs[0]
    p.alignment = align
    p.paragraph_format.space_after = Pt(0)
    p.paragraph_format.space_before = Pt(0)
    p.paragraph_format.line_spacing = 1.1
    run = p.add_run(text)
    set_word_run_font(run, font, font, size=size, bold=bold, color=color)
    cell.vertical_alignment = WD_ALIGN_VERTICAL.CENTER


def add_page_field(paragraph, instruction: str, placeholder: str, font: str, size: float, color: str) -> None:
    begin_run = paragraph.add_run()
    begin = OxmlElement("w:fldChar")
    begin.set(qn("w:fldCharType"), "begin")
    begin_run._r.append(begin)
    instr_run = paragraph.add_run()
    instr = OxmlElement("w:instrText")
    instr.set(qn("xml:space"), "preserve")
    instr.text = f" {instruction} "
    instr_run._r.append(instr)
    separate_run = paragraph.add_run()
    separate = OxmlElement("w:fldChar")
    separate.set(qn("w:fldCharType"), "separate")
    separate_run._r.append(separate)
    placeholder_run = paragraph.add_run(placeholder)
    set_word_run_font(placeholder_run, font, font, size=size, color=color)
    end_run = paragraph.add_run()
    end = OxmlElement("w:fldChar")
    end.set(qn("w:fldCharType"), "end")
    end_run._r.append(end)


def add_omml_equation(paragraph) -> None:
    xml = f"""
    <m:oMathPara {nsdecls("m", "w")}>
      <m:oMath>
        <m:r><w:rPr><w:rFonts w:ascii="Cambria Math" w:hAnsi="Cambria Math"/></w:rPr><m:t>CPI = </m:t></m:r>
        <m:f><m:num><m:r><m:t>EV</m:t></m:r></m:num><m:den><m:r><m:t>AC</m:t></m:r></m:den></m:f>
        <m:r><m:t xml:space="preserve">，  SPI = </m:t></m:r>
        <m:f><m:num><m:r><m:t>EV</m:t></m:r></m:num><m:den><m:r><m:t>PV</m:t></m:r></m:den></m:f>
      </m:oMath>
    </m:oMathPara>
    """
    paragraph._p.append(parse_xml(xml))


def add_vml_textbox(document: Document) -> None:
    paragraph = document.add_paragraph()
    paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
    paragraph.paragraph_format.space_before = Pt(6)
    paragraph.paragraph_format.space_after = Pt(6)
    run = paragraph.add_run()
    vml = f"""
    <w:pict {nsdecls("w")} xmlns:v="urn:schemas-microsoft-com:vml">
      <v:rect style="width:430pt;height:44pt" fillcolor="#DDEBF7" strokecolor="#2F5597" strokeweight="1pt">
        <v:textbox inset="8pt,7pt,8pt,7pt">
          <w:txbxContent>
            <w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:r><w:rPr><w:rFonts w:ascii="微软雅黑" w:hAnsi="微软雅黑" w:eastAsia="微软雅黑"/><w:b/><w:color w:val="1F4E79"/><w:sz w:val="22"/></w:rPr><w:t>文本框 / 形状：转换失败必须给出明确提示，下载只作临时可用手段。</w:t></w:r></w:p>
          </w:txbxContent>
        </v:textbox>
      </v:rect>
    </w:pict>
    """
    run._r.append(parse_xml(vml))


def build_word(sample_dir: Path, assets: Path, fonts: dict[str, Path]) -> Path:
    output = sample_dir / "word" / "spm_course_comprehensive.docx"
    output.parent.mkdir(parents=True, exist_ok=True)
    doc = Document()
    doc.core_properties.title = "SPM-8 D4 综合课程讲义样例"
    doc.core_properties.subject = "Word 字体、版式、表格、图片、形状与公式的真实转换测试"
    doc.core_properties.author = "SPM-8 D4 Preview Spike (synthetic)"
    doc.core_properties.comments = "Synthetic test fixture; not a course deliverable."

    section = doc.sections[0]
    section.page_width, section.page_height = Cm(21.0), Cm(29.7)
    section.top_margin, section.bottom_margin = Cm(2.1), Cm(1.9)
    section.left_margin, section.right_margin = Cm(2.0), Cm(2.0)
    section.header_distance, section.footer_distance = Cm(0.9), Cm(0.8)

    set_word_style_font(doc.styles["Normal"], SONG, "Times New Roman", 10.5)
    doc.styles["Normal"].paragraph_format.space_after = Pt(4)
    doc.styles["Normal"].paragraph_format.line_spacing = 1.25
    set_word_style_font(doc.styles["Heading 1"], YAHEI, YAHEI, 17, bold=True, color="17365D")
    set_word_style_font(doc.styles["Heading 2"], HEI, HEI, 13.5, bold=False, color="1F4E79")
    set_word_style_font(doc.styles["Heading 3"], YAHEI, YAHEI, 11.5, bold=True, color="2F5597")
    for style_name in ("Heading 1", "Heading 2", "Heading 3"):
        doc.styles[style_name].paragraph_format.space_before = Pt(10)
        doc.styles[style_name].paragraph_format.space_after = Pt(4)

    # Running header with a subtle bottom rule.
    header_p = section.header.paragraphs[0]
    header_p.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    hr = header_p.add_run("SPM-8 · D4 资源在线预览技术预研　｜　综合课程讲义样例")
    set_word_run_font(hr, YAHEI, "Arial", size=8.5, color="5C6F82")
    p_pr = header_p._p.get_or_add_pPr()
    borders = OxmlElement("w:pBdr")
    bottom = OxmlElement("w:bottom")
    for key, value in (("w:val", "single"), ("w:sz", "6"), ("w:space", "2"), ("w:color", "9EADBA")):
        bottom.set(qn(key), value)
    borders.append(bottom)
    p_pr.append(borders)

    # Footer with live PAGE / NUMPAGES fields.
    footer_p = section.footer.paragraphs[0]
    footer_p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    for text in ("第 ",):
        run = footer_p.add_run(text)
        set_word_run_font(run, YAHEI, "Arial", size=8.5, color="5C6F82")
    add_page_field(footer_p, "PAGE", "1", YAHEI, 8.5, "5C6F82")
    run = footer_p.add_run(" 页 / 共 ")
    set_word_run_font(run, YAHEI, "Arial", size=8.5, color="5C6F82")
    add_page_field(footer_p, "NUMPAGES", "1", YAHEI, 8.5, "5C6F82")
    run = footer_p.add_run(" 页　｜　合成测试文档，非正式教学材料")
    set_word_run_font(run, YAHEI, "Arial", size=8.5, color="5C6F82")

    # Cover block on page 1.
    title = doc.add_paragraph()
    title.alignment = WD_ALIGN_PARAGRAPH.CENTER
    title.paragraph_format.space_before = Pt(22)
    title.paragraph_format.space_after = Pt(7)
    tr = title.add_run("软件项目管理课程导学")
    set_word_run_font(tr, YAHEI, YAHEI, size=27, bold=True, color="17365D")
    subtitle = doc.add_paragraph()
    subtitle.alignment = WD_ALIGN_PARAGRAPH.CENTER
    subtitle.paragraph_format.space_after = Pt(6)
    sr = subtitle.add_run("从项目生命周期到资源在线预览")
    set_word_run_font(sr, HEI, HEI, size=16, color="2F5597")
    meta = doc.add_paragraph()
    meta.alignment = WD_ALIGN_PARAGRAPH.CENTER
    meta.paragraph_format.space_after = Pt(12)
    mr = meta.add_run("SPM-8 课程项目 · D4 技术预研综合样例 · 2026-12-17")
    set_word_run_font(mr, SONG, "Times New Roman", size=10, color="5C6F82")

    intro = doc.add_paragraph()
    intro.paragraph_format.first_line_indent = Cm(0.74)
    r = intro.add_run("本讲义用于验证 Word 文档经 LibreOffice Headless 转 PDF 后的真实版式。内容为合成教学素材，覆盖中文")
    set_word_run_font(r, SONG, "Times New Roman", size=10.5)
    r = intro.add_run("宋体、微软雅黑与黑体")
    set_word_run_font(r, SONG, "Times New Roman", size=10.5, bold=True, color="9C0006")
    r = intro.add_run("、英文 Times New Roman、多级标题、段落、合并单元格表格、页眉页脚、动态页码、PNG 图片、文本框/形状、OMML 公式与特殊符号。")
    set_word_run_font(r, SONG, "Times New Roman", size=10.5)

    doc.add_heading("一、课程目标与范围", level=1)
    doc.add_heading("1.1 学习目标", level=2)
    for text in (
        "理解软件项目从启动、计划、执行、监控到收尾的生命周期，并能说明每个阶段的关键交付物。",
        "掌握工作分解结构（Work Breakdown Structure, WBS）、关键路径、挣值分析与变更控制的基本方法。",
        "能够从可行性、保真度、性能、安全与运维成本五个维度评价技术方案，并区分实测、推断与未验证项。",
    ):
        p = doc.add_paragraph(style="List Bullet")
        rr = p.add_run(text)
        set_word_run_font(rr, SONG, "Times New Roman", size=10.5)

    doc.add_heading("1.2 字体、公式与特殊符号", level=2)
    font_p = doc.add_paragraph()
    font_p.paragraph_format.left_indent = Cm(0.4)
    for text, face, latin in (
        ("宋体示例：范围、进度、成本、质量。", SONG, "Times New Roman"),
        ("　微软雅黑示例：在线预览与缓存。", YAHEI, "Arial"),
        ("　黑体示例：风险、限制与降级。", HEI, "Arial"),
    ):
        rr = font_p.add_run(text)
        set_word_run_font(rr, face, latin, size=11.5, bold=(face == HEI))
    sym_p = doc.add_paragraph()
    sym_p.paragraph_format.left_indent = Cm(0.4)
    rr = sym_p.add_run("特殊符号：∑ √ ≠ ≤ ≥ × ÷ ± ° α β π → ∞ ℃；“中文引号”、〈书名号〉。")
    set_word_run_font(rr, SONG, "Cambria", size=10.5)
    formula_intro = doc.add_paragraph("挣值分析中的两个常用比率（下方为原生 OMML 分式公式）：")
    for r in formula_intro.runs:
        set_word_run_font(r, SONG, "Times New Roman", size=10.5)
    eq_p = doc.add_paragraph()
    eq_p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    eq_p.paragraph_format.space_before = Pt(3)
    eq_p.paragraph_format.space_after = Pt(4)
    add_omml_equation(eq_p)

    doc.add_heading("1.3 多级标题与列表", level=2)
    doc.add_heading("1.3.1 课堂讨论提纲", level=3)
    for idx, text in enumerate((
        "为什么“能转换为 PDF”不等于“资源预览验收通过”？",
        "当字体缺失时，如何判断是暂时显示差异还是可接受的内容缺陷？",
        "旧版格式的兼容性应由谁确认，如何记录到需求基线？",
    ), start=1):
        p = doc.add_paragraph(style="List Number")
        rr = p.add_run(text)
        set_word_run_font(rr, SONG, "Times New Roman", size=10.5)
    sub = doc.add_paragraph(style="List Bullet 2")
    rr = sub.add_run("提示：请分别给出实测证据、合理推断和仍需验证的假设。")
    set_word_run_font(rr, SONG, "Times New Roman", size=10, italic=True, color="5C6F82")

    doc.add_page_break()
    doc.add_heading("二、项目计划、分工与交付物", level=1)
    p = doc.add_paragraph()
    p.paragraph_format.first_line_indent = Cm(0.74)
    rr = p.add_run("项目计划将范围基准转化为可执行的进度与成本安排。下表故意使用纵向合并与横向合并单元格，以检查转换后的边框、单元格对齐和文字换行。")
    set_word_run_font(rr, SONG, "Times New Roman", size=10.5)

    caption = doc.add_paragraph()
    caption.paragraph_format.space_before = Pt(4)
    caption.paragraph_format.space_after = Pt(3)
    cr = caption.add_run("表 1　课程实验安排（含纵向与横向合并单元格）")
    set_word_run_font(cr, YAHEI, "Arial", size=9.5, bold=True, color="334E68")

    table = doc.add_table(rows=6, cols=4)
    table.style = "Table Grid"
    table.alignment = 1
    widths = [Cm(2.25), Cm(6.1), Cm(5.6), Cm(1.9)]
    headers = ["阶段", "关键活动", "主要交付物", "学时"]
    for c, text in enumerate(headers):
        cell = table.cell(0, c)
        cell.width = widths[c]
        set_word_cell_text(cell, text, bold=True, color="FFFFFF", size=10, font=YAHEI, align=WD_ALIGN_PARAGRAPH.CENTER)
        shade_word_cell(cell, "1F4E79")

    # Rows 3 and 4 share a vertically merged first column.
    table.cell(3, 0).merge(table.cell(4, 0))
    table.cell(3, 1).merge(table.cell(4, 1))
    table.cell(3, 2).merge(table.cell(4, 2))
    table.cell(3, 3).merge(table.cell(4, 3))
    data_rows = [
        (1, 0, "启动"), (1, 1, "制定项目章程，识别干系人并确认范围基线"), (1, 2, "项目章程、范围说明书"), (1, 3, "2"),
        (2, 0, "计划"), (2, 1, "创建工作分解结构（WBS），估算工期与成本"), (2, 2, "WBS 字典、进度与成本基线"), (2, 3, "4"),
        (3, 0, "执行与监控"), (3, 1, "按基线组织课程建设与团队协作；用挣值分析监控偏差并实施变更控制"), (3, 2, "课程资源、进度报告、变更记录、纠偏措施"), (3, 3, "6"),
        (5, 0, "收尾"), (5, 1, "组织验收、归档过程资产并进行项目复盘"), (5, 2, "验收记录、复盘报告"), (5, 3, "4"),
    ]
    for r, c, text in data_rows:
        align = WD_ALIGN_PARAGRAPH.CENTER if c in (0, 3) else WD_ALIGN_PARAGRAPH.LEFT
        set_word_cell_text(table.cell(r, c), text, size=9.2, font=SONG, bold=(c == 0), align=align)
        if c == 0:
            shade_word_cell(table.cell(r, c), "DDEBF7")
    # A final horizontal merge for the total; set text after merging.
    total_cell = table.cell(5, 0).merge(table.cell(5, 1)).merge(table.cell(5, 2))
    set_word_cell_text(total_cell, "合计：课程实验学时", bold=True, size=9.5, font=YAHEI, align=WD_ALIGN_PARAGRAPH.RIGHT)
    shade_word_cell(total_cell, "E2EFDA")
    set_word_cell_text(table.cell(5, 3), "16", bold=True, size=10, font=YAHEI, align=WD_ALIGN_PARAGRAPH.CENTER)
    shade_word_cell(table.cell(5, 3), "E2EFDA")

    doc.add_heading("2.1 阶段交付关系", level=2)
    p = doc.add_paragraph("下图将五个过程组串联起来，用于观察嵌入图片、中文标签与等比缩放：")
    for rr in p.runs:
        set_word_run_font(rr, SONG, "Times New Roman", size=10.5)
    roadmap = assets / "roadmap.png"
    make_roadmap_image(roadmap, fonts)
    pic_p = doc.add_paragraph()
    pic_p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    pic_p.paragraph_format.space_before = Pt(3)
    pic_p.paragraph_format.space_after = Pt(2)
    pic_p.add_run().add_picture(str(roadmap), width=Cm(15.2))
    fig_cap = doc.add_paragraph()
    fig_cap.alignment = WD_ALIGN_PARAGRAPH.CENTER
    fr = fig_cap.add_run("图 1　软件项目生命周期示意（PNG 位图，含中文标签）")
    set_word_run_font(fr, YAHEI, "Arial", size=9, color="5C6F82")

    doc.add_heading("2.2 计划沟通要点", level=2)
    for text in (
        "各工作包必须有唯一主责人、明确交付物与可检查的完成标志。",
        "估算应记录假设与依据；实际数据与计划偏差超过阈值时及时纠偏。",
        "文档、样例与脚本一起评审，测试记录应能定位到日期、命令和环境。",
    ):
        p = doc.add_paragraph(style="List Bullet")
        rr = p.add_run(text)
        set_word_run_font(rr, SONG, "Times New Roman", size=10.5)

    doc.add_page_break()
    doc.add_heading("三、资源在线预览技术路线", level=1)
    p = doc.add_paragraph()
    p.paragraph_format.first_line_indent = Cm(0.74)
    rr = p.add_run("R04 已确认 Word、PPT、Markdown 三类资源都要支持在线预览。Office 文档由后端调用 LibreOffice Headless 转为 PDF，前端使用 pdf.js 展示；Markdown 不经 LibreOffice，而是在浏览器端安全渲染。")
    set_word_run_font(rr, SONG, "Times New Roman", size=10.5)
    doc.add_heading("3.1 转换与展示链路", level=2)
    for text in (
        "上传阶段进行扩展名、MIME/文件魔数、大小白名单校验，并以参数数组调用外部进程，禁止拼接 shell 字符串。",
        "转换阶段采用有界线程池或队列，每次使用独立临时目录与独立 UserInstallation，设置超时、重试上限及残留进程清理。",
        "结果先写入同目录临时文件，校验 %PDF- 文件头、页数与大小后再原子移动到 preview-cache。",
        "缓存键由资源 ID、文件哈希/版本与转换器配置共同决定；原文件替换后自动失效。",
    ):
        p = doc.add_paragraph(style="List Number")
        rr = p.add_run(text)
        set_word_run_font(rr, SONG, "Times New Roman", size=10.5)
    add_vml_textbox(doc)
    doc.add_heading("3.2 质量检查清单", level=2)
    doc.add_heading("3.2.1 转换结果检查", level=3)
    for text in (
        "核对退出码、日志、输出文件是否存在、是否以 %PDF- 开头，并用 PDF 解析库读取页数与文本。",
        "对中文正文、标题、表格内容和页眉页脚进行文本提取比对，不能只看文件大小。",
        "将关键页面渲染为图片，检查字体替换、段落溢出、表格错位、图片清晰度与公式外观。",
    ):
        p = doc.add_paragraph(style="List Bullet")
        rr = p.add_run(text)
        set_word_run_font(rr, SONG, "Times New Roman", size=10.5)
    doc.add_heading("3.2.2 失败与降级", level=3)
    for text in (
        "损坏、空文件、伪装扩展名、不存在路径及不可写输出目录必须产生明确失败信号，不生成伪成功 PDF。",
        "转换超时后按进程树清理 soffice 子进程与临时文件，返回可重试或不可重试错误码。",
        "下载原文件只能作为故障期间的临时可用手段；不能据此把预览标记为验收通过。",
    ):
        p = doc.add_paragraph(style="List Bullet")
        rr = p.add_run(text)
        set_word_run_font(rr, SONG, "Times New Roman", size=10.5)
    doc.add_heading("四、复习与讨论", level=1)
    review = doc.add_paragraph()
    rr = review.add_run("请用一句话概括：技术预研的结论必须建立在可复现实验上；对未验证项保持诚实，对已知限制给出可执行的工程控制。")
    set_word_run_font(rr, HEI, HEI, size=11.5, color="1F4E79")
    footnote_p = doc.add_paragraph()
    fr = footnote_p.add_run("样例说明：本文档为 D4 预研合成 fixture，不代表任何真实课程验收，也不构成教师确认记录。")
    set_word_run_font(fr, SONG, "Times New Roman", size=9, italic=True, color="6B7C93")

    doc.save(output)
    return output


# ---------------------------------------------------------------------------
# PresentationML helpers
# ---------------------------------------------------------------------------


def rgb(hex_value: str) -> PptxRGBColor:
    return PptxRGBColor.from_string(hex_value)


def style_pptx_run(run, text: str, font: str = YAHEI, size: float = 22, bold: bool = False, color: str = "1F2937", italic: bool = False) -> None:
    run.text = text
    run.font.name = font
    run.font.size = PptxPt(size)
    run.font.bold = bold
    run.font.italic = italic
    run.font.color.rgb = rgb(color)
    rpr = run._r.get_or_add_rPr()
    for tag in ("a:ea", "a:cs"):
        node = rpr.find(pptx_qn(tag))
        if node is None:
            node = OxmlElement(tag)
            rpr.append(node)
        node.set("typeface", font)


def add_textbox(slide, left: float, top: float, width: float, height: float, anchor=MSO_ANCHOR.TOP):
    box = slide.shapes.add_textbox(Inches(left), Inches(top), Inches(width), Inches(height))
    tf = box.text_frame
    tf.clear()
    tf.word_wrap = True
    tf.margin_left = Inches(0.04)
    tf.margin_right = Inches(0.04)
    tf.margin_top = Inches(0.02)
    tf.margin_bottom = Inches(0.02)
    tf.vertical_anchor = anchor
    return box


def add_paragraph(tf, spans: list[tuple[str, str, float, bool, str]], first: bool = False, level: int = 0, space_after: float = 8, align=PP_ALIGN.LEFT) -> None:
    p = tf.paragraphs[0] if first else tf.add_paragraph()
    p.level = level
    p.alignment = align
    p.space_after = PptxPt(space_after)
    for text, font, size, bold, color in spans:
        style_pptx_run(p.add_run(), text, font, size, bold, color)


def add_title(slide, title: str, title_font: str = YAHEI, accent: str = "2F5597") -> None:
    box = add_textbox(slide, 0.58, 0.28, 12.1, 0.72)
    add_paragraph(box.text_frame, [(title, title_font, 29, True, "17365D")], first=True, space_after=0)
    bar = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.6), Inches(1.03), Inches(12.05), Inches(0.055))
    bar.fill.solid()
    bar.fill.fore_color.rgb = rgb(accent)
    bar.line.fill.background()


def add_footer(slide, number: int, total: int, dark: bool = False) -> None:
    color = "B8CCE4" if dark else "6B7C93"
    left = add_textbox(slide, 0.6, 7.06, 8.0, 0.28)
    add_paragraph(left.text_frame, [("SPM-8 · D4 资源预览技术预研 · 合成样例", YAHEI, 10, False, color)], first=True, space_after=0)
    right = add_textbox(slide, 11.1, 7.06, 1.55, 0.28)
    add_paragraph(right.text_frame, [(f"{number} / {total}", YAHEI, 10, False, color)], first=True, space_after=0, align=PP_ALIGN.RIGHT)


def set_shape_fill_line(shape, fill: str, line: str | None = None, radius: bool = True) -> None:
    shape.fill.solid()
    shape.fill.fore_color.rgb = rgb(fill)
    if line:
        shape.line.color.rgb = rgb(line)
        shape.line.width = PptxPt(1.2)
    else:
        shape.line.fill.background()


def add_shape_text(shape, paragraphs: list[list[tuple[str, str, float, bool, str]]], align=PP_ALIGN.CENTER, anchor=MSO_ANCHOR.MIDDLE, margins: float = 0.08) -> None:
    tf = shape.text_frame
    tf.clear()
    tf.word_wrap = True
    tf.vertical_anchor = anchor
    tf.margin_left = Inches(margins)
    tf.margin_right = Inches(margins)
    tf.margin_top = Inches(0.02)
    tf.margin_bottom = Inches(0.02)
    for index, spans in enumerate(paragraphs):
        add_paragraph(tf, spans, first=(index == 0), space_after=2, align=align)


def build_ppt(sample_dir: Path, assets: Path, fonts: dict[str, Path]) -> Path:
    output = sample_dir / "slides" / "spm_course_deck.pptx"
    output.parent.mkdir(parents=True, exist_ok=True)
    prs = Presentation()
    prs.slide_width = Inches(13.333)
    prs.slide_height = Inches(7.5)
    blank = prs.slide_layouts[6]
    TOTAL = 5
    prs.core_properties.title = "SPM-8 D4 综合课程演示样例"
    prs.core_properties.author = "SPM-8 D4 Preview Spike (synthetic)"
    prs.core_properties.comments = "Synthetic fixture; not a course deliverable."

    # Slide 1: cover with shapes and a dark background.
    s = prs.slides.add_slide(blank)
    bg = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, 0, 0, prs.slide_width, prs.slide_height)
    set_shape_fill_line(bg, "17365D")
    for left, top, size, color in ((10.3, -0.8, 2.9, "2F5597"), (11.65, 4.6, 1.7, "1F7A8C"), (9.95, 1.05, 0.32, "F2B134")):
        circle = s.shapes.add_shape(MSO_SHAPE.OVAL, Inches(left), Inches(top), Inches(size), Inches(size))
        set_shape_fill_line(circle, color)
    ribbon = s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(0.82), Inches(1.45), Inches(4.85), Inches(0.48))
    set_shape_fill_line(ribbon, "2F5597")
    add_shape_text(ribbon, [[("SPM-8 · 软件项目管理课程", HEI, 15, True, "FFFFFF")]], align=PP_ALIGN.CENTER)
    cover_title = add_textbox(s, 0.78, 2.22, 9.0, 1.05)
    add_paragraph(cover_title.text_frame, [("资源在线预览技术预研", YAHEI, 42, True, "FFFFFF")], first=True, space_after=0)
    cover_sub = add_textbox(s, 0.82, 3.5, 9.2, 0.65)
    add_paragraph(cover_sub.text_frame, [("Word · PowerPoint · Markdown", "Times New Roman", 25, False, "DCE6F2")], first=True, space_after=0)
    line = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.86), Inches(4.44), Inches(2.2), Inches(0.065))
    set_shape_fill_line(line, "F2B134")
    desc = add_textbox(s, 0.82, 4.8, 9.5, 1.0)
    add_paragraph(desc.text_frame, [("综合课程样例：中文字体、图表、图片、形状与多页演示", SONG, 22, False, "E8EEF7")], first=True, space_after=0)
    author = add_textbox(s, 0.82, 6.15, 9.5, 0.5)
    add_paragraph(author.text_frame, [("SPM-8 D4 技术预研　｜　2026-12-17　｜　合成测试文档，非正式教学材料", YAHEI, 13, False, "B8CCE4")], first=True, space_after=0)
    add_footer(s, 1, TOTAL, dark=True)

    # Slide 2: multi-level bullets and three requested Chinese fonts.
    s = prs.slides.add_slide(blank)
    s.background.fill.solid()
    s.background.fill.fore_color.rgb = rgb("FFFFFF")
    add_title(s, "课程目标与范围", YAHEI)
    body = add_textbox(s, 0.72, 1.42, 7.15, 5.05)
    add_paragraph(body.text_frame, [("● ", YAHEI, 19, True, "2F5597"), ("掌握范围、进度、成本与质量的平衡", YAHEI, 22, False, "1F2937")], first=True, space_after=11)
    add_paragraph(body.text_frame, [("● ", YAHEI, 19, True, "2F5597"), ("能够识别课程资源在线预览的风险", SONG, 22, False, "1F2937")], space_after=11)
    add_paragraph(body.text_frame, [("● ", YAHEI, 19, True, "2F5597"), ("用事实和数据评价技术方案", SONG, 22, False, "1F2937")], space_after=4)
    for sub in ("实测：退出码、耗时、PDF 页数与版式", "推断：部署依赖与并发容量", "未验证：未取得真实 MS Office 旧格式文件"):
        add_paragraph(body.text_frame, [("– ", HEI, 19, True, "1F7A8C"), (sub, SONG, 19, False, "334E68")], level=1, space_after=5)
    add_paragraph(body.text_frame, [("● ", YAHEI, 19, True, "2F5597"), ("理解版本、缓存与安全边界", SONG, 22, False, "1F2937")], space_after=8)

    callout = s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(8.28), Inches(1.48), Inches(4.42), Inches(2.55))
    set_shape_fill_line(callout, "E8F1FB", "9DB8D9")
    add_shape_text(callout, [
        [("核心口径", HEI, 24, True, "17365D")],
        [("Word、PPT、Markdown 三类在线预览均为 R04 已确认的必须范围，不得用下载替代验收。", SONG, 19, False, "1F2937")],
    ], align=PP_ALIGN.LEFT, anchor=MSO_ANCHOR.TOP, margins=0.18)
    formula = s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(8.28), Inches(4.3), Inches(4.42), Inches(2.02))
    set_shape_fill_line(formula, "FFF7E0", "E0A800")
    add_shape_text(formula, [
        [("公式与特殊符号", HEI, 20, True, "7A4B00")],
        [("CPI = EV ÷ AC，SPI = EV ÷ PV", YAHEI, 17, False, "5C3D00")],
        [("σ² = Σ(x − μ)² ÷ N　≠　≤　≥", YAHEI, 15, False, "5C3D00")],
        [("±  ℃  π ≈ 3.1416  √2  →  ∞", SONG, 15, False, "5C3D00")],
    ], align=PP_ALIGN.LEFT, anchor=MSO_ANCHOR.MIDDLE, margins=0.18)
    s.notes_slide.notes_text_frame.text = "讲解提示：强调 R04 的三类预览都是已确认范围，不能用下载后查看替代验收。SRC_NOTES_SENTINEL_D4"
    add_footer(s, 2, TOTAL)

    # Slide 3: native editable chart plus a merged-cell table.
    s = prs.slides.add_slide(blank)
    add_title(s, "阶段工时：原生图表与合并单元格表格", HEI)
    chart_data = CategoryChartData()
    chart_data.categories = ["启动", "计划", "执行", "监控", "收尾"]
    chart_data.add_series("计划工时", (16.0, 24.0, 40.0, 24.0, 8.0))
    chart_data.add_series("实际工时", (18.0, 22.0, 44.0, 26.0, 10.0))
    chart = s.shapes.add_chart(XL_CHART_TYPE.COLUMN_CLUSTERED, Inches(0.58), Inches(1.42), Inches(7.42), Inches(5.22), chart_data).chart
    chart.has_title = True
    chart.chart_title.text_frame.text = "五个阶段的计划与实际工时（人时）"
    chart.has_legend = True
    chart.legend.position = XL_LEGEND_POSITION.BOTTOM
    chart.legend.include_in_layout = False
    chart.font.name = YAHEI
    chart.font.size = PptxPt(12)
    plot = chart.plots[0]
    plot.has_data_labels = True
    plot.data_labels.font.size = PptxPt(10)
    plot.series[0].format.fill.solid()
    plot.series[0].format.fill.fore_color.rgb = rgb("4472C4")
    plot.series[1].format.fill.solid()
    plot.series[1].format.fill.fore_color.rgb = rgb("ED7D31")

    tbl_shape = s.shapes.add_table(7, 4, Inches(8.25), Inches(1.5), Inches(4.5), Inches(3.9))
    table = tbl_shape.table
    for col, width in enumerate((1.3, 1.07, 1.07, 1.06)):
        table.columns[col].width = Inches(width)
    table.cell(0, 0).merge(table.cell(0, 3))
    values = [
        ["阶段工时对照（单位：人时）", "", "", ""],
        ["阶段", "计划", "实际", "偏差"],
        ["启动", "16", "18", "+2"],
        ["计划", "24", "22", "−2"],
        ["执行", "40", "44", "+4"],
        ["监控", "24", "26", "+2"],
        ["收尾", "8", "10", "+2"],
    ]
    for r in range(7):
        for c in range(4):
            cell = table.cell(r, c)
            cell.margin_left = Inches(0.05)
            cell.margin_right = Inches(0.05)
            cell.margin_top = Inches(0.03)
            cell.margin_bottom = Inches(0.03)
            cell.vertical_anchor = MSO_ANCHOR.MIDDLE
            if r == 0:
                cell.text = values[r][c]
                fill = "17365D"
            else:
                cell.text = values[r][c]
                fill = "D9E7F5" if r == 1 else ("F4F8FC" if r % 2 == 0 else "FFFFFF")
            cell.fill.solid()
            cell.fill.fore_color.rgb = rgb(fill)
            for p in cell.text_frame.paragraphs:
                p.alignment = PP_ALIGN.CENTER if (r == 0 or c > 0) else PP_ALIGN.LEFT
                p.space_after = PptxPt(0)
                for run in p.runs:
                    style_pptx_run(run, run.text, YAHEI, 14 if r != 0 else 15, bold=(r <= 1), color="FFFFFF" if r == 0 else "1F2937")
    note = add_textbox(s, 8.25, 5.6, 4.5, 1.0)
    add_paragraph(note.text_frame, [("表 1：首行为横向合并单元格；数据用于版式测试，并非真实项目核算。", YAHEI, 12, False, "5C6F82")], first=True, space_after=0)
    add_footer(s, 3, TOTAL)

    # Slide 4: raster illustration + text boxes/shapes/arrows.
    s = prs.slides.add_slide(blank)
    add_title(s, "资源在线预览技术路线", YAHEI)
    pipeline = assets / "pipeline.png"
    make_pipeline_image(pipeline, fonts)
    s.shapes.add_picture(str(pipeline), Inches(0.58), Inches(1.5), width=Inches(6.6))
    steps = [
        ("① 上传校验", "白名单、大小、文件头与哈希", "DCE9F7", "1F4E79"),
        ("② 隔离转换", "独立配置、超时、原子落盘", "D9F0EE", "0D5C63"),
        ("③ 缓存预览", "资源 ID + 文件哈希/版本", "E4F3E4", "246B3F"),
    ]
    top = 1.5
    for idx, (head, detail, fill, text_color) in enumerate(steps):
        shape = s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(7.52), Inches(top), Inches(5.18), Inches(0.98))
        set_shape_fill_line(shape, fill, line=text_color)
        add_shape_text(shape, [
            [(head + "　", YAHEI, 20, True, text_color), (detail, SONG, 16, False, text_color)],
        ], align=PP_ALIGN.LEFT, anchor=MSO_ANCHOR.MIDDLE, margins=0.16)
        if idx < len(steps) - 1:
            arrow = s.shapes.add_shape(MSO_SHAPE.DOWN_ARROW, Inches(9.86), Inches(top + 1.02), Inches(0.42), Inches(0.33))
            set_shape_fill_line(arrow, "6B7C93")
        top += 1.37
    md_note = s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(7.52), Inches(5.73), Inches(5.18), Inches(0.95))
    set_shape_fill_line(md_note, "FFF4D6", "E0A800")
    add_shape_text(md_note, [
        [("Markdown：markdown-it + DOMPurify", HEI, 18, True, "7A4B00")],
        [("不经 LibreOffice；本轮仅确认路线，页面属 M2", SONG, 15, False, "7A4B00")],
    ], align=PP_ALIGN.CENTER, anchor=MSO_ANCHOR.MIDDLE)
    add_footer(s, 4, TOTAL)

    # Slide 5: discussion / risk notes, including speaker notes absent from PDF.
    s = prs.slides.add_slide(blank)
    add_title(s, "风险、边界与课堂讨论", HEI)
    body = add_textbox(s, 0.78, 1.42, 11.85, 4.9)
    bullets = [
        ("实测通过", " .docx / .pptx 在隔离配置下可转为可读 PDF；中文、表格、图片可核对。", "0D6B4A"),
        ("需要确认", "旧版 .doc / .ppt 是否纳入 Q-01；教师确认前不得缩减 R04 范围。", "B25E00"),
        ("失败形态", "损坏、空文件、伪装扩展名或不可写目录不会生成伪成功 PDF；下载不等于预览验收。", "B42318"),
        ("工程控制", "白名单、防注入、有界线程池、超时、进程树清理、原子写入和版本化缓存。", "1F4E79"),
        ("证据口径", "把实测通过、仅推断与未验证分开记录；结论须可由脚本复现。", "5B3FA0"),
    ]
    for index, (lead, rest, color) in enumerate(bullets):
        add_paragraph(body.text_frame, [("● ", YAHEI, 19, True, color), (lead + "：", YAHEI, 22, True, color), (rest, SONG, 21, False, "1F2937")], first=(index == 0), space_after=15)
    banner = s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(0.78), Inches(6.2), Inches(11.85), Inches(0.55))
    set_shape_fill_line(banner, "E8F1FB")
    add_shape_text(banner, [[("D4 只做技术预研与结论，不实现 M1 业务功能或完整预览页面。", YAHEI, 18, True, "17365D")]], align=PP_ALIGN.CENTER)
    add_footer(s, 5, TOTAL)

    prs.save(output)
    return output


def build_markdown(sample_dir: Path) -> Path:
    path = sample_dir / "markdown" / "course_preview_route.md"
    path.parent.mkdir(parents=True, exist_ok=True)
    content = """# 资源在线预览路线（Markdown 合成样例）

> **用途**：D4 明确 Markdown 预览的推荐路线。它**不走 LibreOffice**，而是由前端 `markdown-it` 渲染、`DOMPurify` 净化后在浏览器展示。本轮只确认路线，不实现页面。

## 1. 三类资源对照

| 资源类型 | 推荐扩展名 | 预览路线 | 本轮证据 |
| --- | --- | --- | --- |
| Word | `.docx`；`.doc` 待确认 | LibreOffice Headless → PDF → pdf.js | 实际转换与渲染 |
| PowerPoint | `.pptx`；`.ppt` 待确认 | LibreOffice Headless → PDF → pdf.js | 实际转换与渲染 |
| Markdown | `.md` | markdown-it + DOMPurify → 安全 HTML | 仅路线确认，未实现页面 |

## 2. 期望的安全渲染约束

- 默认关闭原始 HTML，或仅允许经过白名单配置的标签/属性。
- 输出 HTML 必须经过 `DOMPurify`，禁止事件处理器、脚本、内联样式注入和危险 URL 协议。
- 图片与链接地址应受控；外链建议添加 `rel="noopener noreferrer"`。
- 不把教师上传的 Markdown 直接作为 Vue 模板或注入 `v-html` 的未净化内容。

## 3. 基本语法覆盖

**加粗**、*斜体*、`行内代码`、[示例链接](https://example.invalid/resource)、脚注式说明（纯文本）。

1. 有序列表：标题层级
2. 无序列表、引用、围栏代码块
3. 表格与中文段落：范围、进度、成本、质量、风险

```json
{"resourceId": 42, "version": 3, "preview": "markdown"}
```

## 4. 故意保留的安全负例（不得直接渲染）

下面的内容用于提醒后续实现与测试：未经净化的 HTML 不可直接插入页面。

```html
<img src="x" onerror="alert('xss')">
<script>alert('must be removed by DOMPurify')</script>
```

原始 HTML 负例：<img src="x" onerror="alert('xss-sentinel')"> <script>alert('raw-script-sentinel')</script>

--- 

*合成测试样例 · SPM-8 D4 · 2026-12-17*
"""
    path.write_text(content, encoding="utf-8")
    return path


def build_advanced_deck(sample_dir: Path, core_pptx: Path) -> Path:
    """Copy the clean deck and add one legacy comment + one entrance animation.

    python-pptx 1.0.2 does not author comments or animation, so these two OOXML
    payloads are injected deliberately into a separate fixture.  This lets the
    spike observe what happens to non-visual presentation data in PDF.  Real
    PowerPoint playback of this synthetic timing tree is not claimed as tested.
    """
    output = sample_dir / "slides" / "spm_advanced_risks.pptx"
    lro = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    p_ns = "http://schemas.openxmlformats.org/presentationml/2006/main"
    rel_ns = "http://schemas.openxmlformats.org/package/2006/relationships"
    ct_ns = "http://schemas.openxmlformats.org/package/2006/content-types"
    comment = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        f'<p:cmLst xmlns:p="{p_ns}">'
        '<p:cm authorId="0" dt="2026-12-17T08:00:00.000Z" idx="1">'
        '<p:pos x="12" y="12"/><p:text>审阅批注：请核对公式与表格排版。SRC_COMMENT_SENTINEL_D4</p:text>'
        "</p:cm></p:cmLst>"
    )
    authors = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        f'<p:cmAuthorLst xmlns:p="{p_ns}">'
        '<p:cmAuthor id="0" name="SPM-8 D4 预研" initials="D4" lastIdx="1" clrIdx="0"/>'
        "</p:cmAuthorLst>"
    )
    timing = f"""
    <p:timing xmlns:p="{p_ns}">
      <p:tnLst><p:par><p:cTn id="1" dur="indefinite" restart="never" nodeType="tmRoot"><p:childTnLst>
        <p:seq concurrent="1" nextAc="seek"><p:cTn id="2" dur="indefinite" nodeType="mainSeq"><p:childTnLst>
          <p:par><p:cTn id="3" fill="hold"><p:stCondLst><p:cond delay="indefinite"/></p:stCondLst><p:childTnLst>
            <p:par><p:cTn id="4" fill="hold"><p:stCondLst><p:cond delay="0"/></p:stCondLst><p:childTnLst>
              <p:par><p:cTn id="5" presetID="10" presetClass="entr" presetSubtype="0" fill="hold" grpId="0" nodeType="clickEffect">
                <p:stCondLst><p:cond delay="0"/></p:stCondLst><p:childTnLst>
                  <p:set><p:cBhvr><p:cTn id="6" dur="1" fill="hold"><p:stCondLst><p:cond delay="0"/></p:stCondLst></p:cTn>
                    <p:tgtEl><p:spTgt spid="5"/></p:tgtEl><p:attrNameLst><p:attrName>style.visibility</p:attrName></p:attrNameLst>
                  </p:cBhvr><p:to><p:strVal val="visible"/></p:to></p:set>
                </p:childTnLst>
              </p:cTn></p:par>
            </p:childTnLst></p:cTn></p:par>
          </p:childTnLst></p:cTn></p:par>
        </p:childTnLst></p:cTn></p:seq>
      </p:childTnLst></p:cTn></p:par></p:tnLst>
    </p:timing>
    """
    with zipfile.ZipFile(core_pptx) as zin:
        replacements: dict[str, bytes] = {}
        additions: dict[str, bytes] = {
            "ppt/comments/comment1.xml": comment.encode("utf-8"),
            "ppt/commentAuthors.xml": authors.encode("utf-8"),
        }
        ct = etree.fromstring(zin.read("[Content_Types].xml"))
        for part, content_type in (
            ("/ppt/comments/comment1.xml", "application/vnd.openxmlformats-officedocument.presentationml.comments+xml"),
            ("/ppt/commentAuthors.xml", "application/vnd.openxmlformats-officedocument.presentationml.commentAuthors+xml"),
        ):
            etree.SubElement(ct, f"{{{ct_ns}}}Override", PartName=part, ContentType=content_type)
        replacements["[Content_Types].xml"] = etree.tostring(ct, xml_declaration=True, encoding="UTF-8", standalone=True)

        pres_rels = etree.fromstring(zin.read("ppt/_rels/presentation.xml.rels"))
        used = {node.get("Id") for node in pres_rels}
        rid = "rId101"
        while rid in used:
            rid = "rId" + str(int(rid[3:]) + 1)
        etree.SubElement(pres_rels, f"{{{rel_ns}}}Relationship", Id=rid, Type=f"{lro}/commentAuthors", Target="commentAuthors.xml")
        replacements["ppt/_rels/presentation.xml.rels"] = etree.tostring(pres_rels, xml_declaration=True, encoding="UTF-8", standalone=True)

        slide2_rels = etree.fromstring(zin.read("ppt/slides/_rels/slide2.xml.rels"))
        used = {node.get("Id") for node in slide2_rels}
        rid = "rId101"
        while rid in used:
            rid = "rId" + str(int(rid[3:]) + 1)
        etree.SubElement(slide2_rels, f"{{{rel_ns}}}Relationship", Id=rid, Type=f"{lro}/comments", Target="../comments/comment1.xml")
        replacements["ppt/slides/_rels/slide2.xml.rels"] = etree.tostring(slide2_rels, xml_declaration=True, encoding="UTF-8", standalone=True)

        slide2 = etree.fromstring(zin.read("ppt/slides/slide2.xml"))
        # CT_Slide order: cSld, clrMapOvr, transition?, timing?, extLst?.
        slide2.append(etree.fromstring(timing.encode("utf-8")))
        replacements["ppt/slides/slide2.xml"] = etree.tostring(slide2, xml_declaration=True, encoding="UTF-8", standalone=True)

        # Write into memory first: deterministic ZipInfo timestamps, no partial file.
        buffer = io.BytesIO()
        with zipfile.ZipFile(buffer, "w", compression=zipfile.ZIP_DEFLATED) as zout:
            for info in zin.infolist():
                data = replacements.get(info.filename, zin.read(info.filename))
                fixed = zipfile.ZipInfo(info.filename, date_time=(2026, 12, 17, 8, 0, 0))
                fixed.compress_type = zipfile.ZIP_DEFLATED
                fixed.external_attr = 0o600 << 16
                zout.writestr(fixed, data)
            for name, data in additions.items():
                fixed = zipfile.ZipInfo(name, date_time=(2026, 12, 17, 8, 0, 0))
                fixed.compress_type = zipfile.ZIP_DEFLATED
                fixed.external_attr = 0o600 << 16
                zout.writestr(fixed, data)
    output.write_bytes(buffer.getvalue())
    return output


def build_failures(sample_dir: Path, valid_docx: Path, valid_pptx: Path) -> list[Path]:
    directory = sample_dir / "failures"
    directory.mkdir(parents=True, exist_ok=True)
    outputs: list[Path] = []
    empty_docx = directory / "empty.docx"
    empty_docx.write_bytes(b"")
    outputs.append(empty_docx)
    empty_pptx = directory / "empty.pptx"
    empty_pptx.write_bytes(b"")
    outputs.append(empty_pptx)
    raw_docx = valid_docx.read_bytes()
    truncated = directory / "corrupt_truncated.docx"
    truncated.write_bytes(raw_docx[: max(256, len(raw_docx) // 3)])
    outputs.append(truncated)
    plain = directory / "plain_text_as.docx"
    plain.write_text("这不是一个有效的 DOCX 容器，只是把纯文本改了扩展名。corrupt-by-extension\n", encoding="utf-8")
    outputs.append(plain)
    # A real image with a document extension exercises sniffing/error handling.
    png = Image.new("RGB", (32, 32), "#4472C4")
    img_path = directory / "image_as.pptx"
    png.save(img_path, format="PNG")
    outputs.append(img_path)
    return outputs


def auto_soffice() -> Path | None:
    candidates = []
    if os.environ.get("SPM_SOFFICE"):
        candidates.append(Path(os.environ["SPM_SOFFICE"]))
    # This host's validated, admin-free install is the TDF PortableApps build
    # unpacked into an ASCII-only per-user path.  SPM_SOFFICE overrides it.
    local_app_data = os.environ.get("LOCALAPPDATA")
    if local_app_data:
        portable = Path(local_app_data) / "spm-d4" / "LibreOfficePortable-26.2.4" / "App" / "libreoffice" / "program"
        candidates.extend([portable / "soffice.com", portable / "soffice.exe"])
    candidates.extend([
        ROOT / ".cache" / "tools" / "LibreOfficePortable-26.2.4" / "App" / "libreoffice" / "program" / "soffice.com",
        ROOT / ".cache" / "tools" / "LibreOfficePortable-26.2.4" / "App" / "libreoffice" / "program" / "soffice.exe",
        Path("C:/Program Files/LibreOffice/program/soffice.exe"),
        Path("C:/Program Files (x86)/LibreOffice/program/soffice.exe"),
    ])
    for candidate in candidates:
        if candidate.is_file():
            return candidate
    found = shutil.which("soffice") or shutil.which("libreoffice")
    return Path(found) if found else None


def export_legacy(soffice: Path, work: Path, source: Path, target_ext: str, samples: Path) -> Path:
    profile_root = work / "legacy-profiles"
    profile_root.mkdir(parents=True, exist_ok=True)
    profile = profile_root / ("legacy-" + target_ext + "-" + os.urandom(3).hex())
    staging = work / "legacy-staging"
    staging.mkdir(parents=True, exist_ok=True)
    target = source.parent / (source.stem + "." + target_ext)
    cmd = [
        str(soffice), "--headless", "--nologo", "--nodefault", "--nofirststartwizard",
        f"-env:UserInstallation={profile.resolve().as_uri()}",
        "--convert-to", target_ext, "--outdir", str(staging), str(source),
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=90)
    produced = staging / target.name
    if proc.returncode != 0 or not produced.is_file() or produced.stat().st_size == 0:
        raise RuntimeError(f"Legacy export failed for {target.name}: exit={proc.returncode} stdout={proc.stdout!r} stderr={proc.stderr!r}")
    shutil.copy2(produced, target)
    print(f"legacy-export: {source.name} -> {target.name} ({target.stat().st_size} bytes), exit=0")
    return target


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--samples-dir", type=Path, default=DEFAULT_SAMPLES)
    parser.add_argument("--work-dir", type=Path, default=DEFAULT_WORK)
    parser.add_argument("--soffice", type=Path, default=None)
    parser.add_argument("--legacy", action="store_true", help="also export committed .doc/.ppt via LibreOffice")
    args = parser.parse_args()

    samples = args.samples_dir.resolve()
    work = args.work_dir.resolve()
    work.mkdir(parents=True, exist_ok=True)
    fonts = font_pair(work)
    docx = build_word(samples, work, fonts)
    pptx = build_ppt(samples, work, fonts)
    advanced_pptx = build_advanced_deck(samples, pptx)
    markdown = build_markdown(samples)
    failures = build_failures(samples, docx, pptx)
    generated = {"docx": docx, "pptx": pptx, "pptx-advanced": advanced_pptx, "markdown": markdown, "failures": failures}
    if args.legacy:
        lo = args.soffice or auto_soffice()
        if lo is None:
            raise FileNotFoundError("LibreOffice not found; pass --soffice or set SPM_SOFFICE")
        generated["doc"] = export_legacy(lo, work, docx, "doc", samples)
        generated["ppt"] = export_legacy(lo, work, pptx, "ppt", samples)
    manifest = []
    for key, value in generated.items():
        if isinstance(value, list):
            for path in value:
                manifest.append({"kind": key, "path": path.relative_to(samples).as_posix(), "bytes": path.stat().st_size})
        else:
            manifest.append({"kind": key, "path": value.relative_to(samples).as_posix(), "bytes": value.stat().st_size})
    manifest_path = work / "generated-manifest.json"
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    for item in manifest:
        print(f"{item['path']}: {item['bytes']} bytes")
    print(f"Generated {len(manifest)} sample files under {samples}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
