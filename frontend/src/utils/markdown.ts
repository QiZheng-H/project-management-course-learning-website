import DOMPurify, { type Config } from 'dompurify'
import MarkdownIt from 'markdown-it'

/**
 * 资源 Markdown 在线预览的安全渲染（1.3.4）。
 *
 * 三层防线：
 * 1. markdown-it 关闭原始 HTML（html: false），教师上传的标签只会被转义为文本；
 * 2. 链接/图片协议白名单：链接仅允许 http(s)、mailto、页内锚点与相对地址，图片仅允许 https 与相对地址，
 *    拒绝 javascript:、data:、vbscript:、file:、协议相对地址（//host）以及反斜杠变体；外链强制
 *    target="_blank" + rel="noopener noreferrer nofollow"；
 * 3. DOMPurify 二次净化并限制标签/属性白名单、禁止内联样式、事件处理器与危险 URI。
 *
 * 渲染结果才允许通过 v-html 插入页面；不要把原始 Markdown 直接绑定到 v-html。
 */

const SCHEME_PATTERN = /^[a-z][a-z0-9+.-]*:/i
const CONTROL_PATTERN = /[\u0000-\u001f\u007f]/

const SAFE_URI_REGEXP = /^(?:https?:\/\/|mailto:|#|\/(?!\/)|(?!\/\/)[^:\\]*$)/i

const markdown = new MarkdownIt({
  html: false,
  linkify: true,
  breaks: false,
  typographer: false,
})

function isSafeLinkTarget(rawUrl: string): boolean {
  const url = rawUrl.trim()
  if (!url || CONTROL_PATTERN.test(url) || url.includes('\\') || url.startsWith('//')) {
    return false
  }
  if (SCHEME_PATTERN.test(url)) {
    return /^(?:https?:\/\/|mailto:)/i.test(url)
  }
  // 无协议：页内锚点、站内绝对路径与相对路径。
  return true
}

function isSafeImageTarget(rawUrl: string): boolean {
  const url = rawUrl.trim()
  if (!url || CONTROL_PATTERN.test(url) || url.includes('\\') || url.startsWith('//')) {
    return false
  }
  if (SCHEME_PATTERN.test(url)) {
    // 图片只允许 https，禁用 data:/http:/javascript: 等协议。
    return /^https:\/\//i.test(url)
  }
  return true
}

markdown.validateLink = (url: string): boolean => isSafeLinkTarget(url)

type RenderRule = (
  tokens: Parameters<NonNullable<typeof markdown.renderer.rules.link_open>>[0],
  idx: number,
  options: Parameters<NonNullable<typeof markdown.renderer.rules.link_open>>[2],
  env: unknown,
  self: Parameters<NonNullable<typeof markdown.renderer.rules.link_open>>[4],
) => string

const defaultLinkOpen: RenderRule = (tokens, idx, options, _env, self) =>
  self.renderToken(tokens, idx, options)

markdown.renderer.rules.link_open = (tokens, idx, options, env, self) => {
  const token = tokens[idx]
  token.attrSet('target', '_blank')
  token.attrSet('rel', 'noopener noreferrer nofollow')
  return defaultLinkOpen(tokens, idx, options, env, self)
}

markdown.renderer.rules.image = (tokens, idx, options, env, self) => {
  const token = tokens[idx]
  const src = token.attrGet('src') ?? ''
  if (!isSafeImageTarget(src)) {
    // 不安全或不受控的图片地址：降级为纯文本 alt，不产生可加载的 <img>。
    return markdown.utils.escapeHtml(token.content || '')
  }
  token.attrSet('loading', 'lazy')
  token.attrSet('referrerpolicy', 'no-referrer')
  return defaultLinkOpen(tokens, idx, options, env, self)
}

const SANITIZE_CONFIG: Config = {
  ALLOWED_TAGS: [
    'a',
    'p',
    'br',
    'hr',
    'strong',
    'em',
    'del',
    's',
    'blockquote',
    'code',
    'pre',
    'ul',
    'ol',
    'li',
    'h1',
    'h2',
    'h3',
    'h4',
    'h5',
    'h6',
    'table',
    'thead',
    'tbody',
    'tr',
    'th',
    'td',
    'img',
    'sup',
    'sub',
  ],
  ALLOWED_ATTR: ['href', 'title', 'target', 'rel', 'src', 'alt', 'loading', 'referrerpolicy'],
  ALLOW_DATA_ATTR: false,
  ALLOW_ARIA_ATTR: false,
  FORBID_TAGS: [
    'style',
    'script',
    'iframe',
    'object',
    'embed',
    'form',
    'input',
    'button',
    'textarea',
    'select',
    'option',
    'link',
    'meta',
    'base',
    'svg',
    'math',
    'video',
    'audio',
    'source',
  ],
  FORBID_ATTR: ['style', 'srcset', 'action', 'formaction', 'poster', 'xlink:href'],
  ALLOWED_URI_REGEXP: SAFE_URI_REGEXP,
}

/** 将 Markdown 源文本渲染为已净化 HTML；任何原始 HTML/脚本/事件处理器都不会进入输出。 */
export function renderMarkdownSafely(source: string): string {
  if (!source) return ''
  const rendered = markdown.render(source)
  return DOMPurify.sanitize(rendered, SANITIZE_CONFIG)
}

/** 仅用于开发自检/负例验证：判断链接是否在允许的协议与路径范围内。 */
export function isSafeMarkdownLink(url: string): boolean {
  return isSafeLinkTarget(url)
}
