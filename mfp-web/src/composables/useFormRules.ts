/**
 * 表单联动规则执行器（V1.2）
 *
 * 与后端 FormRuleEvaluator.java 逐字同构：
 *   canon / isEmpty / coerce / evalOp / evaluate / MAX_PASSES=4 / 指纹防环
 *
 * 执行语义：顺序执行、后覆盖前；状态维度 visible / required / data 彼此独立；
 * 条件字段或动作目标不在 allowedKeys（权限可见集）时跳过，被裁剪字段不可被联动复活。
 *
 * 前端差异仅一处：setValue 会写回 modelValue（填表人需要看到预填结果）；
 * 后端只写内存副本，绝不持久化。
 */
import { nextTick, onMounted, onUnmounted, ref, watch, type Ref } from 'vue'
import {
  canon,
  coerceCheckbox,
  coerceDefault,
  fieldType,
  isValueType,
  type FormField,
  type NormalizedSchema,
  type ThenAction,
  type WhenDef
} from '../utils/formSchema'

export const MAX_PASSES = 4

export interface RuleState {
  visible: Map<string, boolean>
  required: Map<string, boolean>
  /** 临时数据副本；前端把 setValue 的差异写回 modelValue */
  data: Record<string, any>
}

export interface UseFormRulesOptions {
  schema: Ref<NormalizedSchema>
  modelValue: Record<string, any>
  /** 权限可见键集：TaskDetail 取 Object.keys(modelValue)（服务端已补可见空字段 null） */
  visibleKeys: Ref<string[]>
  /** readonly 时 false：不执行规则、不写值 */
  enabled: Ref<boolean>
  onEffectiveRequired?: (keys: string[]) => void
}

function emptyState(): RuleState {
  return { visible: new Map(), required: new Map(), data: {} }
}

/** 浅拷贝数据副本；CHECKBOX 旧值归一化为数组（只改副本，不回写源数据） */
function cloneData(schema: NormalizedSchema, values: Record<string, any>): Record<string, any> {
  const data: Record<string, any> = {}
  const source = values || {}
  for (const k of Object.keys(source)) {
    const v = source[k]
    data[k] = Array.isArray(v) ? [...v] : v
  }
  for (const f of schema.fields) {
    if (fieldType(f) === 'CHECKBOX' && Object.prototype.hasOwnProperty.call(data, f.key)) {
      data[f.key] = coerceCheckbox(data[f.key])
    }
  }
  return data
}

/** 5 个操作符；返回 null 表示未知 op（整条规则跳过） */
export function evalOp(when: WhenDef, data: Record<string, any>, type: string): boolean | null {
  const op = String(when?.op ?? '')
  const actual = data[String(when?.field ?? '')]
  const expected = when?.value
  switch (op) {
    case 'eq':
      return canon(actual) === canon(expected)
    case 'ne':
      return canon(actual) !== canon(expected)
    case 'empty':
      return actual === null || actual === undefined || (Array.isArray(actual) ? actual.length === 0 : canon(actual) === '')
    case 'notEmpty':
      return !(actual === null || actual === undefined || (Array.isArray(actual) ? actual.length === 0 : canon(actual) === ''))
    case 'contains': {
      if (type === 'CHECKBOX' || Array.isArray(actual)) {
        const target = canon(expected)
        return coerceCheckbox(actual).some((x: unknown) => canon(x) === target)
      }
      if (type === 'SELECT' || type === 'RADIO') return canon(actual) === canon(expected)
      return canon(actual).includes(canon(expected))
    }
    default:
      return null
  }
}

/** 稳定指纹：严格按 fields 数组顺序拼接，禁止键序遍历 */
export function fingerprint(fields: FormField[], state: RuleState): string {
  let out = ''
  for (const f of fields) {
    out += f.key
      + '=' + (state.visible.get(f.key) !== false ? '1' : '0')
      + (state.required.get(f.key) === true ? '1' : '0')
      + canon(state.data[f.key])
      + ';'
  }
  return out
}

/** 有效必填集：required && visible && 在可见键集内 */
export function effectiveRequiredKeys(
  schema: NormalizedSchema,
  state: RuleState,
  allowed: Set<string>
): string[] {
  return schema.fields
    .filter(f => state.required.get(f.key) === true && state.visible.get(f.key) !== false && allowed.has(f.key))
    .map(f => f.key)
}

function applyAction(action: ThenAction, targetField: FormField | undefined, state: RuleState): void {
  if (!targetField) return
  const target = action.target
  switch (action.action) {
    case 'show':
      state.visible.set(target, true)
      break
    case 'hide':
      state.visible.set(target, false)
      break
    case 'required':
      state.required.set(target, true)
      break
    case 'optional':
      state.required.set(target, false)
      break
    case 'setValue': {
      if (!isValueType(fieldType(targetField))) break
      const coerced = coerceDefault(action.value, fieldType(targetField))
      state.data[target] = Array.isArray(coerced) ? [...coerced] : coerced
      break
    }
    default:
      break
  }
}

/** 纯函数求值（无副作用），前后端同构 */
export function evaluate(
  schema: NormalizedSchema,
  values: Record<string, any>,
  allowedKeys: Set<string> | string[]
): RuleState {
  const allowed = allowedKeys instanceof Set ? allowedKeys : new Set(allowedKeys)
  const fieldMap = new Map<string, FormField>()
  const state: RuleState = {
    visible: new Map(),
    required: new Map(),
    data: cloneData(schema, values)
  }
  for (const f of schema.fields) {
    fieldMap.set(f.key, f)
    state.visible.set(f.key, true)
    state.required.set(f.key, f.required === true)
  }

  const seen = new Set<string>()
  for (let pass = 0; pass < MAX_PASSES; pass++) {
    const before = fingerprint(schema.fields, state)
    if (seen.has(before)) break
    seen.add(before)

    for (const rule of schema.rules) {
      if (!rule.when || !allowed.has(rule.when.field)) continue
      const condField = fieldMap.get(rule.when.field)
      const hit = evalOp(rule.when, state.data, condField ? fieldType(condField) : 'TEXT')
      if (hit !== true) continue
      for (const action of rule.then || []) {
        if (!allowed.has(action.target)) continue
        applyAction(action, fieldMap.get(action.target), state)
      }
    }

    if (fingerprint(schema.fields, state) === before) break
  }
  return state
}

/**
 * 组合式 API：watch 表单值 → 合并调度 → 求值 → setValue 仅值变化时写回。
 */
export function useFormRules(options: UseFormRulesOptions): {
  run: () => RuleState
  state: Ref<RuleState>
  dispose: () => void
} {
  const state = ref<RuleState>(emptyState())
  let applying = false
  let dirty = false
  let disposed = false
  const stops: Array<() => void> = []

  const run = (): RuleState => {
    if (disposed || !options.enabled.value) {
      state.value = emptyState()
      return state.value
    }
    applying = true
    try {
      const allowed = new Set(options.visibleKeys.value)
      const next = evaluate(options.schema.value, options.modelValue, allowed)
      // write-only-if-changed：避免 setValue 自触发与指纹振荡
      for (const f of options.schema.value.fields) {
        if (!allowed.has(f.key) || !isValueType(fieldType(f))) continue
        const nextValue = next.data[f.key]
        const oldValue = options.modelValue[f.key]
        if (canon(nextValue) !== canon(oldValue)) {
          options.modelValue[f.key] = Array.isArray(nextValue) ? [...nextValue] : nextValue
        }
      }
      state.value = next
      options.onEffectiveRequired?.(effectiveRequiredKeys(options.schema.value, next, allowed))
    } finally {
      applying = false
    }
    return state.value
  }

  const schedule = (): void => {
    if (disposed || applying) return
    dirty = true
    void nextTick(() => {
      if (disposed || applying || !dirty) return
      dirty = false
      run()
    })
  }

  stops.push(watch(() => options.modelValue, schedule, { deep: true, flush: 'post' }))
  stops.push(watch([options.schema, options.visibleKeys, options.enabled], schedule))

  onMounted(() => {
    run()
  })

  const dispose = (): void => {
    if (disposed) return
    disposed = true
    stops.forEach(stop => stop())
  }
  onUnmounted(dispose)

  return { run, state, dispose }
}
