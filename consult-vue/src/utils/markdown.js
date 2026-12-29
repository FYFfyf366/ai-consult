import { marked } from 'marked'
import DOMPurify from 'dompurify'

marked.setOptions({ gfm: true, breaks: true })

/**
 * 允许的标签/属性白名单（保留问诊消息常用的标题/列表/表格/代码/链接）
 */
const SANITIZE_CONFIG = {
  ALLOWED_TAGS: [
    'p',
    'br',
    'hr',
    'h1',
    'h2',
    'h3',
    'h4',
    'h5',
    'h6',
    'strong',
    'b',
    'em',
    'i',
    'del',
    'blockquote',
    'pre',
    'code',
    'span',
    'div',
    'ul',
    'ol',
    'li',
    'table',
    'thead',
    'tbody',
    'tr',
    'th',
    'td',
    'a',
    'img'
  ],
  ALLOWED_ATTR: ['href', 'title', 'src', 'alt', 'class', 'align', 'colspan', 'rowspan', 'target', 'rel'],
  // 禁止 javascript:/data: 等危险协议与外链打开方式
  ALLOW_DATA_ATTR: false,
  ALLOW_UNKNOWN_PROTOCOLS: false
}

/**
 * Markdown 渲染（问诊消息支持标题/列表/表格）
 * marked v12 已移除内置 sanitize，这里用 DOMPurify 做 XSS 过滤后再交给 v-html
 */
export function renderMarkdown(text) {
  if (!text) return ''
  const html = marked.parse(String(text))
  return DOMPurify.sanitize(String(html), SANITIZE_CONFIG)
}
