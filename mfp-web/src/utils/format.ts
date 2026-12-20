/**
 * 通用格式化工具 —— 消除 V1.0 中 20 个页面重复的 pad()/日期格式化代码
 */

/** 工号补零：1 → 00000001（保留非数字输入原样） */
export function padEmpNo(value: unknown, len = 8): string {
  if (value === null || value === undefined || value === '') return ''
  const s = String(value)
  return /^\d+$/.test(s) ? s.padStart(len, '0') : s
}

/** 日期时间格式化：yyyy-MM-dd HH:mm:ss，支持 Date/string/number，非法值返回占位符 */
export function fmtDateTime(value: unknown, placeholder = '—'): string {
  if (!value) return placeholder
  const d = value instanceof Date ? value : new Date(String(value))
  if (Number.isNaN(d.getTime())) return placeholder
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

/** Element Plus 表格列专用格式化器，直接传给 :formatter 即可 */
export function dateTimeFormatter(_row: any, _column: any, cellValue: any): string {
  return fmtDateTime(cellValue)
}

/** 日期格式化（不含时间） */
export function fmtDate(value: unknown, placeholder = '—'): string {
  const s = fmtDateTime(value, placeholder)
  return s === placeholder ? s : s.slice(0, 10)
}

/**
 * 安全解析 JSON：解析失败时返回 fallback，不抛异常。
 * 统一收编页面中的 JSON.parse try/catch 守卫（历史脏数据兼容）。
 */
export function safeJsonParse<T>(text: unknown, fallback: T): T {
  if (typeof text !== 'string' || !text) return fallback
  try {
    return JSON.parse(text) as T
  } catch {
    return fallback
  }
}

/** 金额千分位（保留 2 位小数） */
export function fmtAmount(value: unknown): string {
  const n = Number(value)
  if (!Number.isFinite(n)) return '—'
  return n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
