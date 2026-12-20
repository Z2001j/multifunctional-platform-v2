/**
 * 表单 Schema 工具（V1.2）
 *
 * 职责：类型定义、旧 schema 归一化/降级、默认值与 CHECKBOX 值归一化、
 *      前后端共用的规则语义原语（canon / isEmpty / coerceDefault）。
 *
 * 约定：
 * 1. Schema 的所有字段都是可选的，读端一律 normalizeSchema 后再使用；
 * 2. canon 顺序敏感（数组按完整序列比较），成员判断走 contains；
 * 3. 0 与 false 不算空值；null / undefined / '' / [] 才算空；
 * 4. 本文件与后端 FormRuleEvaluator.java 逐字同构，禁止引入宿主语言特性。
 */
import { safeJsonParse } from './format'

/** 最大列数（用户可配 1~4，铁律） */
export const MAX_COLUMNS = 4

/** 5 个操作符（铁律：不做 else / 禁用 / 只读） */
export const OPS: readonly string[] = ['eq', 'ne', 'contains', 'empty', 'notEmpty']

/** 5 个动作 */
export const ACTIONS: readonly string[] = ['show', 'hide', 'required', 'optional', 'setValue']

/** 受支持的控件类型（未知类型运行时按只读文本渲染，新保存被后端拒绝） */
export const TYPES: readonly string[] = [
  'TEXT', 'TEXTAREA', 'AMOUNT', 'DATE', 'SELECT', 'RADIO', 'CHECKBOX', 'USER', 'DEPT', 'ATTACHMENT'
]

/** 支持 defaultValue / setValue 的类型 */
export const VALUE_FIELD_TYPES: readonly string[] = [
  'TEXT', 'AMOUNT', 'DATE', 'SELECT', 'RADIO', 'CHECKBOX'
]

/** 支持 contains 操作符的类型 */
export const CONTAINS_FIELD_TYPES: readonly string[] = [
  'TEXT', 'TEXTAREA', 'SELECT', 'RADIO', 'CHECKBOX'
]

/** 需要配置选项的类型 */
export const OPTION_FIELD_TYPES: readonly string[] = ['SELECT', 'RADIO', 'CHECKBOX']

export type FieldSpan = 'auto' | 'full'

export interface FormField {
  key: string
  label: string
  /** 保留声明类型即可；未知类型以字符串原样透传，渲染端降级为纯文本 */
  type: string
  required: boolean
  span: FieldSpan
  options: string[]
  defaultValue?: any
  placeholder: string
  tip: string
  min?: number
  max?: number
  /** 设计器编辑用；buildSchema 时转换为 options 数组 */
  optionsStr?: string
  [extra: string]: any
}

export interface WhenDef {
  field: string
  op: string
  value?: any
}

export interface ThenAction {
  target: string
  action: string
  value?: any
}

export interface RuleDef {
  id: string
  when: WhenDef
  then: ThenAction[]
}

export interface NormalizedSchema {
  layout: { columns: number }
  fields: FormField[]
  rules: RuleDef[]
  raw: string | object
}

/** 钳制列数：非数字 / 越界 / 小数统一降级 */
export function clampColumns(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? Math.min(MAX_COLUMNS, Math.max(1, Math.floor(n))) : 1
}

/** 分栏 Grid 的 CSS 变量样式（设计器画布与 FormRenderer 共用，保证预览与运行一致） */
export function gridStyle(columns: number): Record<string, string> {
  return { '--fr-cols': String(clampColumns(columns)) }
}

/** 规则 id 生成（与设计器 RuleEditor 一致） */
export function makeRuleId(): string {
  return `r_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`
}

/**
 * 归一化比较值：null/undefined → "∅"；数组 → "[a|b]"；
 * 数字 → 去尾零的十进制；其它 → String(v).trim()。
 */
export function canon(v: unknown): string {
  if (v === null || v === undefined) return '∅'
  if (Array.isArray(v)) return '[' + v.map(canon).join('|') + ']'
  if (typeof v === 'number') return String(v)
  return String(v).trim()
}

/** 统一空值判定：0 与 false 不算空 */
export function isEmpty(v: unknown): boolean {
  if (v === null || v === undefined) return true
  if (Array.isArray(v)) return v.length === 0
  return canon(v) === ''
}

/** CHECKBOX 旧值兜底：数组→副本；null/''→[]；其它标量→[v] */
export function coerceCheckbox(v: unknown): any[] {
  if (v === null || v === undefined) return []
  if (Array.isArray(v)) return [...v]
  if (String(v).trim() === '') return []
  return [v]
}

/**
 * 按字段类型转换默认值 / setValue 的值；不支持的类型返回 undefined（调用方忽略动作）。
 * 支持类型一律原样返回 v（含 null），与后端 coerceValue 同构：null 的 canon 两端都是 "∅"。
 */
export function coerceDefault(v: unknown, type: string): any {
  if (!VALUE_FIELD_TYPES.includes(type)) return undefined
  if (type === 'CHECKBOX') return coerceCheckbox(v)
  if (type === 'AMOUNT') {
    if (typeof v === 'number') return v
    const s = v === null || v === undefined ? '' : String(v).trim()
    if (s === '') return v
    const n = Number(s)
    return Number.isFinite(n) ? n : v
  }
  return v
}

export function isValueType(type: string): boolean {
  return VALUE_FIELD_TYPES.includes(type)
}

export function isContainsType(type: string): boolean {
  return CONTAINS_FIELD_TYPES.includes(type)
}

/** 取字段类型，缺省 TEXT */
export function fieldType(field: FormField | undefined | null): string {
  if (!field) return 'TEXT'
  return field.type === undefined || field.type === null || field.type === '' ? 'TEXT' : String(field.type)
}

/** 规则选项文案（供 RuleEditor 使用） */
export const OP_LABELS: Record<string, string> = {
  eq: '等于', ne: '不等于', contains: '包含', empty: '为空', notEmpty: '不为空'
}
export const ACTION_LABELS: Record<string, string> = {
  show: '显示', hide: '隐藏', required: '设为必填', optional: '设为选填', setValue: '设置值'
}

/** 归一化单个字段（保留未知属性，宽松兼容） */
export function normalizeField(raw: any): FormField {
  const key = String(raw?.key ?? '')
  const type = raw?.type === undefined || raw?.type === null || raw?.type === ''
    ? 'TEXT'
    : String(raw.type)
  const options = Array.isArray(raw?.options)
    ? raw.options.map((o: unknown) => String(o))
    : []
  const min = typeof raw?.min === 'number' ? raw.min : undefined
  const max = typeof raw?.max === 'number' ? raw.max : undefined
  return {
    ...raw,
    key,
    label: raw?.label === undefined || raw?.label === null || String(raw.label).trim() === ''
      ? key
      : String(raw.label),
    type,
    required: raw?.required === true,
    span: raw?.span === 'full' ? 'full' : 'auto',
    options,
    optionsStr: options.join('\n'),
    defaultValue: raw?.defaultValue,
    placeholder: typeof raw?.placeholder === 'string' ? raw.placeholder : '',
    tip: typeof raw?.tip === 'string' ? raw.tip : '',
    min,
    max
  }
}

/** 归一化单条规则；id 缺省自动生成 */
export function normalizeRule(raw: any): RuleDef {
  const when = raw?.when && typeof raw.when === 'object' ? raw.when : {}
  const then = Array.isArray(raw?.then)
    ? raw.then.filter((a: any) => a && typeof a === 'object').map((a: any) => ({
        target: String(a.target ?? ''),
        action: String(a.action ?? ''),
        value: a.value
      }))
    : []
  return {
    id: typeof raw?.id === 'string' && raw.id ? raw.id : makeRuleId(),
    when: {
      field: String(when.field ?? ''),
      op: String(when.op ?? ''),
      value: when.value
    },
    then
  }
}

/**
 * Schema 归一化：同时接受 JSON 字符串与后端已反序列化的对象。
 * 历史 P0 缺陷：TaskDetail 用 safeJsonParse 解析 Map 得到 {}，字段全被吞；此处两者兼容。
 */
export function normalizeSchema(raw: unknown): NormalizedSchema {
  const obj: any = typeof raw === 'string'
    ? safeJsonParse<any>(raw, {})
    : (raw && typeof raw === 'object' ? raw : {})
  const layout = obj.layout && typeof obj.layout === 'object' && !Array.isArray(obj.layout)
    ? obj.layout
    : {}
  const fields = Array.isArray(obj.fields)
    ? obj.fields
        .filter((f: any) => f && typeof f === 'object' && f.key !== null && f.key !== undefined && String(f.key).trim() !== '')
        .map(normalizeField)
    : []
  const rules = Array.isArray(obj.rules)
    ? obj.rules.filter((r: any) => r && typeof r === 'object').map(normalizeRule)
    : []
  return {
    layout: { columns: clampColumns(layout.columns) },
    fields,
    rules,
    raw: obj
  }
}

/** 展示用文本：数组用「、」连接（与 InstanceDetail 原有实现一致） */
export function displayValue(v: unknown): string {
  if (Array.isArray(v)) return v.map(x => (x === null || x === undefined ? '' : String(x))).join('、')
  if (v === null || v === undefined || v === '') return '—'
  return String(v)
}
