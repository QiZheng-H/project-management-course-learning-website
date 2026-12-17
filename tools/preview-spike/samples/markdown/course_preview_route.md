# 资源在线预览路线（Markdown 合成样例）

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
