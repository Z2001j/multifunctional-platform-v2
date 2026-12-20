/**
 * 流程画布 SVG 导出（纯前端，无第三方依赖）
 *
 * 颜色全部来自运行时的 --mfp-* token；token 缺失时使用中性色兜底，
 * 因此导出的文件在浅色/暗色主题下都能保持可读。
 */

export interface FlowSvgNode {
  key: string
  type: string
  name: string
  x: number
  y: number
  parentKey?: string | null
  level?: number
  subFlow?: { procKey?: string; condition?: string; mode?: string } | null
}

export interface FlowSvgEdge {
  from: string
  to: string
  condition?: string | null
  label?: string | null
}

const NODE_W = 168
const NODE_H = 72
const COMPACT_W = 110
const COMPACT_H = 48
const PAD = 40
const TITLE_H = 34

/** 从 <html> 读取 token 的实际计算值，支持 var() 嵌套引用 */
const cssVar = (name: string, depth = 0): string => {
  if (typeof document === 'undefined' || depth > 5) return ''
  const raw = window.getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  if (!raw) return ''
  const nested = raw.match(/^var\(\s*(--[^,\s)]+)(?:\s*,\s*(.+))?\)$/)
  if (nested) return cssVar(nested[1], depth + 1) || (nested[2] || '').trim()
  return raw
}

const color = (token: string, fallback: string): string => cssVar(token, 0) || fallback

const esc = (value: unknown): string => String(value ?? '')
  .replace(/&/g, '&amp;')
  .replace(/</g, '&lt;')
  .replace(/>/g, '&gt;')
  .replace(/"/g, '&quot;')
  .replace(/'/g, '&apos;')

const sizeOf = (type: string) => (
  type === 'START' || type === 'END'
    ? { w: COMPACT_W, h: COMPACT_H }
    : { w: NODE_W, h: NODE_H }
)

const strokeOf = (type: string, c: Record<string, string>): string => {
  if (type === 'START' || type === 'END' || type === 'CC') return c.success
  if (type === 'EXCLUSIVE_GATEWAY' || type === 'PARALLEL_GATEWAY' || type === 'SERVICE') return c.warning
  return c.primary
}

const ellipsis = (text: string, max: number): string => {
  const chars = Array.from(text)
  return chars.length > max ? chars.slice(0, max - 1).join('') + '…' : text
}

/** 粗估文本宽度：中日韩字符按 12px，其余按 7px，用于连线 label 背景 */
const textWidth = (text: string): number => Array.from(text)
  .reduce((sum, ch) => sum + (/[\u4e00-\u9fff]/.test(ch) ? 12 : 7), 0)

/**
 * 生成完整 SVG 文档字符串。
 * @param nodes 画布节点（位置为节点左上角）
 * @param edges 画布连线
 * @param title 流程名称（作为图内标题与兜底文件名）
 */
export const buildFlowSvg = (
  nodes: FlowSvgNode[],
  edges: FlowSvgEdge[],
  title: string,
): string => {
  const c = {
    primary: color('--mfp-color-primary', 'steelblue'),
    success: color('--mfp-color-success', 'seagreen'),
    warning: color('--mfp-color-warning', 'darkorange'),
    danger: color('--mfp-color-danger', 'indianred'),
    text: color('--mfp-color-text-primary', 'black'),
    secondary: color('--mfp-color-text-secondary', 'slategray'),
    bg: color('--mfp-color-bg-card', 'white'),
    muted: color('--mfp-color-bg-muted', 'whitesmoke'),
    border: color('--mfp-color-border-light', 'lightgray'),
    edge: color('--mfp-color-slate-400', 'slategray'),
  }

  const safeNodes = (nodes || []).filter(n => n && n.key)
  const nodeMap = new Map<string, FlowSvgNode>(safeNodes.map(n => [String(n.key), n]))
  const boxes = safeNodes.map(n => {
    const { w, h } = sizeOf(String(n.type || ''))
    return {
      node: n,
      x: Number.isFinite(Number(n.x)) ? Number(n.x) : 0,
      y: Number.isFinite(Number(n.y)) ? Number(n.y) : 0,
      w,
      h,
    }
  })

  const minX = boxes.length ? Math.min(...boxes.map(b => b.x)) - PAD : 0
  const minY = boxes.length ? Math.min(...boxes.map(b => b.y)) - PAD - TITLE_H : 0
  const maxX = boxes.length ? Math.max(...boxes.map(b => b.x + b.w)) + PAD : 800
  const maxY = boxes.length ? Math.max(...boxes.map(b => b.y + b.h)) + PAD : 480
  const width = Math.max(320, maxX - minX)
  const height = Math.max(240, maxY - minY)
  const viewBox = `${minX} ${minY} ${width} ${height}`

  const parts: string[] = []
  parts.push('<?xml version="1.0" encoding="UTF-8"?>')
  parts.push(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="${viewBox}" width="${Math.round(width)}" height="${Math.round(height)}" role="img">`)
  parts.push(`<title>${esc(title || '流程')}</title>`)
  parts.push(`<defs><marker id="mfp-arrow" viewBox="0 0 10 6" refX="9" refY="3" markerWidth="8" markerHeight="6" orient="auto" markerUnits="strokeWidth"><path d="M0,0 L10,3 L0,6 Z" fill="${c.edge}"/></marker></defs>`)
  parts.push(`<rect x="${minX}" y="${minY}" width="${width}" height="${height}" fill="${c.bg}"/>`)
  parts.push(`<text x="${minX + PAD}" y="${minY + PAD + 8}" font-family="sans-serif" font-size="18" font-weight="600" fill="${c.text}">${esc(ellipsis(String(title || '未命名流程'), 40))}</text>`)

  // 连线先画，避免压住节点卡片
  for (const edge of edges || []) {
    if (!edge || !edge.from || !edge.to) continue
    const source = boxes.find(b => b.node.key === edge.from)
    const target = boxes.find(b => b.node.key === edge.to)
    if (!source || !target) continue
    const x1 = source.x + source.w
    const y1 = source.y + source.h / 2
    const x2 = target.x
    const y2 = target.y + target.h / 2
    const bend = Math.max(40, Math.abs(x2 - x1) * 0.45)
    const path = `M ${x1},${y1} C ${x1 + bend},${y1} ${x2 - bend},${y2} ${x2},${y2}`
    parts.push(`<path d="${path}" fill="none" stroke="${c.edge}" stroke-width="1.6" marker-end="url(#mfp-arrow)"/>`)
    const label = String(edge.condition || edge.label || '').trim()
    if (label) {
      const short = ellipsis(label, 28)
      const tw = textWidth(short) + 12
      const mx = (x1 + x2) / 2
      const my = (y1 + y2) / 2 - 8
      parts.push(`<rect x="${mx - tw / 2}" y="${my - 13}" width="${tw}" height="20" rx="4" fill="${c.bg}" stroke="${c.border}"/>`)
      parts.push(`<text x="${mx}" y="${my + 1}" text-anchor="middle" font-family="sans-serif" font-size="11" fill="${c.secondary}">${esc(short)}</text>`)
    }
  }

  for (const box of boxes) {
    const n = box.node
    const stroke = strokeOf(String(n.type || ''), c)
    const dashed = n.parentKey ? ' stroke-dasharray="6 4"' : ''
    parts.push(`<g>`)
    parts.push(`<title>${esc(n.name || n.key)}</title>`)
    parts.push(`<rect x="${box.x}" y="${box.y}" width="${box.w}" height="${box.h}" rx="8" fill="${c.bg}" stroke="${stroke}" stroke-width="1.6"${dashed}/>`)
    if (n.parentKey) {
      parts.push(`<rect x="${box.x}" y="${box.y + 8}" width="4" height="${box.h - 16}" rx="2" fill="${c.primary}"/>`)
    }
    parts.push(`<text x="${box.x + 12}" y="${box.y + 24}" font-family="sans-serif" font-size="13" font-weight="600" fill="${c.text}">${esc(ellipsis(String(n.name || n.key), 16))}</text>`)
    parts.push(`<text x="${box.x + 12}" y="${box.y + 42}" font-family="sans-serif" font-size="11" fill="${c.secondary}">${esc(String(n.type || ''))}${n.parentKey ? ' · 层级: ' + esc(n.parentKey) : ''}</text>`)
    if (n.subFlow?.procKey) {
      parts.push(`<text x="${box.x + 12}" y="${box.y + 59}" font-family="sans-serif" font-size="10" fill="${c.warning}">↳ 子流程: ${esc(n.subFlow.procKey)}</text>`)
    }
    parts.push(`</g>`)
  }

  parts.push('</svg>')
  return parts.join('\n')
}

/** 文件名安全处理：去掉系统非法字符，限制长度 */
export const safeFlowFileName = (name: string, version: number | string | undefined): string => {
  const clean = String(name || '未命名流程')
    .replace(/[\\/:*?"<>|\r\n\t]/g, '_')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 80) || '未命名流程'
  return `${clean}-v${version ?? '0'}.svg`
}

/** 触发浏览器下载，并在下载后释放 ObjectURL */
export const downloadFlowSvg = (svg: string, filename: string): void => {
  const blob = new Blob([svg], { type: 'image/svg+xml;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}
