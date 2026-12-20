<template>
  <div class="re-root">
    <div
      v-for="(rule, i) in rules"
      :key="rule.id || i"
      class="re-card"
      :class="{ 're-card--invalid': ruleErrors(rule).length > 0 }"
    >
      <div class="re-card-head">
        <span class="re-card-title">规则 {{ i + 1 }}</span>
        <span class="re-card-id mono">{{ rule.id }}</span>
        <span class="re-spacer"></span>
        <el-button text size="small" :disabled="i === 0" @click="moveRule(i, -1)">
          <AppIcon name="ArrowUp" />
        </el-button>
        <el-button text size="small" :disabled="i === rules.length - 1" @click="moveRule(i, 1)">
          <AppIcon name="ArrowDown" />
        </el-button>
        <el-button text size="small" type="danger" @click="removeRule(i)">
          <AppIcon name="Close" />
        </el-button>
      </div>

      <div class="re-line">
        <span class="re-kw">当</span>
        <el-select :model-value="rule.when.field" placeholder="条件字段" class="re-field" @update:model-value="v => onWhenFieldChange(rule, v)">
          <el-option v-for="f in fieldOptions" :key="f.value" :label="f.label" :value="f.value" />
        </el-select>
        <el-select v-model="rule.when.op" class="re-op" @change="onOpChange(rule)">
          <el-option v-for="o in opOptions" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <template v-if="!['empty', 'notEmpty'].includes(rule.when.op)">
          <el-select
            v-if="isChoiceType(fieldTypeOf(rule.when.field))"
            :model-value="rule.when.value"
            clearable
            placeholder="比较值"
            class="re-value"
            @update:model-value="v => { rule.when.value = v }"
          >
            <el-option v-for="o in optionsOf(rule.when.field)" :key="o" :label="o" :value="o" />
          </el-select>
          <el-input-number
            v-else-if="fieldTypeOf(rule.when.field) === 'AMOUNT'"
            :model-value="rule.when.value"
            controls-position="right"
            placeholder="比较值"
            class="re-value"
            @update:model-value="v => { rule.when.value = v }"
          />
          <el-date-picker
            v-else-if="fieldTypeOf(rule.when.field) === 'DATE'"
            :model-value="rule.when.value"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="比较值"
            class="re-value"
            @update:model-value="v => { rule.when.value = v }"
          />
          <el-input
            v-else
            v-model="rule.when.value"
            placeholder="比较值"
            class="re-value"
          />
        </template>
        <span v-else class="re-hint">（该操作符无需比较值）</span>
      </div>

      <div v-for="(action, j) in rule.then || []" :key="j" class="re-line re-action">
        <span class="re-kw">则</span>
        <el-select :model-value="action.target" placeholder="目标字段" class="re-field" @update:model-value="v => onTargetChange(action, v)">
          <el-option v-for="f in fieldOptions" :key="f.value" :label="f.label" :value="f.value" />
        </el-select>
        <el-select :model-value="action.action" class="re-op" @update:model-value="v => onActionChange(action, v)">
          <el-option v-for="a in actionOptions" :key="a.value" :label="a.label" :value="a.value" />
        </el-select>
        <template v-if="action.action === 'setValue'">
          <el-select
            v-if="fieldTypeOf(action.target) === 'CHECKBOX'"
            :model-value="arrayValue(action.value)"
            multiple
            placeholder="选择值（数组）"
            class="re-value"
            @update:model-value="v => { action.value = [...v] }"
          >
            <el-option v-for="o in optionsOf(action.target)" :key="o" :label="o" :value="o" />
          </el-select>
          <el-select
            v-else-if="isChoiceType(fieldTypeOf(action.target))"
            :model-value="action.value"
            clearable
            placeholder="设置值"
            class="re-value"
            @update:model-value="v => { action.value = v }"
          >
            <el-option v-for="o in optionsOf(action.target)" :key="o" :label="o" :value="o" />
          </el-select>
          <el-input-number
            v-else-if="fieldTypeOf(action.target) === 'AMOUNT'"
            :model-value="action.value"
            controls-position="right"
            class="re-value"
            @update:model-value="v => { action.value = v }"
          />
          <el-date-picker
            v-else-if="fieldTypeOf(action.target) === 'DATE'"
            :model-value="action.value"
            type="date"
            value-format="YYYY-MM-DD"
            class="re-value"
            @update:model-value="v => { action.value = v }"
          />
          <el-input v-else v-model="action.value" placeholder="设置值" class="re-value" />
        </template>
        <span v-else class="re-hint">（无附带值）</span>
        <el-button text size="small" type="danger" @click="removeAction(rule, j)">
          <AppIcon name="Close" />
        </el-button>
      </div>

      <div class="re-line">
        <el-button text size="small" type="primary" @click="addAction(rule)">＋ 添加动作</el-button>
      </div>

      <div v-if="ruleErrors(rule).length" class="re-errors">
        <div v-for="(msg, k) in ruleErrors(rule)" :key="k" class="re-error">{{ msg }}</div>
      </div>
    </div>

    <el-button size="small" @click="addRule">＋ 新增规则</el-button>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from './AppIcon.vue'
import {
  ACTIONS,
  ACTION_LABELS,
  coerceCheckbox,
  fieldType,
  isContainsType,
  isValueType,
  makeRuleId,
  OPS,
  OP_LABELS,
  type FormField,
  type RuleDef,
  type ThenAction
} from '../utils/formSchema'

const props = defineProps<{
  rules: RuleDef[]
  fields: FormField[]
}>()
const emit = defineEmits<{
  (e: 'update:rules', rules: RuleDef[]): void
}>()

const opOptions = OPS.map(value => ({ value, label: OP_LABELS[value] || value }))
const actionOptions = ACTIONS.map(value => ({ value, label: ACTION_LABELS[value] || value }))
const fieldOptions = computed(() => props.fields.map(f => ({
  label: `${f.label}（${f.key}）`,
  value: f.key
})))

function fieldOf(key: string): FormField | undefined {
  return props.fields.find(f => f.key === key)
}

function fieldTypeOf(key: string): string {
  const f = fieldOf(key)
  return f ? fieldType(f) : 'TEXT'
}

function optionsOf(key: string): string[] {
  const f = fieldOf(key)
  return f ? (f.options || []) : []
}

function isChoiceType(type: string): boolean {
  return type === 'SELECT' || type === 'RADIO' || type === 'CHECKBOX'
}

function arrayValue(v: unknown): any[] {
  return coerceCheckbox(v)
}

function touch(): void {
  emit('update:rules', [...props.rules])
}

function addRule(): void {
  const first = props.fields[0]
  props.rules.push({
    id: makeRuleId(),
    when: { field: first ? first.key : '', op: 'eq', value: undefined },
    then: []
  })
  touch()
}

function removeRule(index: number): void {
  props.rules.splice(index, 1)
  touch()
}

function moveRule(index: number, delta: number): void {
  const target = index + delta
  if (target < 0 || target >= props.rules.length) return
  const copy = [...props.rules]
  ;[copy[index], copy[target]] = [copy[target], copy[index]]
  props.rules.splice(0, props.rules.length, ...copy)
  touch()
}

function addAction(rule: RuleDef): void {
  if (!Array.isArray(rule.then)) rule.then = []
  const first = props.fields[0]
  rule.then.push({ target: first ? first.key : '', action: 'show' })
  touch()
}

function removeAction(rule: RuleDef, index: number): void {
  rule.then.splice(index, 1)
  touch()
}

function onWhenFieldChange(rule: RuleDef, value: unknown): void {
  rule.when.field = String(value ?? '')
  rule.when.value = undefined
  touch()
}

function onOpChange(rule: RuleDef): void {
  if (rule.when.op === 'empty' || rule.when.op === 'notEmpty') rule.when.value = undefined
  touch()
}

function onTargetChange(action: ThenAction, value: unknown): void {
  action.target = String(value ?? '')
  if (action.action === 'setValue' && fieldTypeOf(action.target) === 'CHECKBOX') {
    action.value = []
  } else {
    action.value = undefined
  }
  touch()
}

function onActionChange(action: ThenAction, value: unknown): void {
  action.action = String(value ?? '')
  if (action.action === 'setValue' && fieldTypeOf(action.target) === 'CHECKBOX') {
    action.value = []
  }
  touch()
}

/** 即时校验提示：悬空 target / 非法枚举 / 类型不兼容；后端 validateSchema 仍为权威校验 */
function ruleErrors(rule: RuleDef): string[] {
  const errors: string[] = []
  const whenField = fieldOf(rule.when.field)
  if (!whenField) errors.push(`条件字段「${rule.when.field || '空'}」不存在`)
  if (!OPS.includes(rule.when.op)) errors.push('操作符非法')
  if (whenField && rule.when.op === 'contains' && !isContainsType(fieldType(whenField))) {
    errors.push('contains 不支持该字段类型')
  }
  if (!Array.isArray(rule.then) || rule.then.length === 0) errors.push('至少配置一个动作')
  for (const action of rule.then || []) {
    const target = fieldOf(action.target)
    if (!target) errors.push(`动作目标「${action.target || '空'}」不存在`)
    if (!ACTIONS.includes(action.action)) errors.push('动作非法')
    if (action.action === 'setValue' && target) {
      if (!isValueType(fieldType(target))) errors.push(`字段「${target.label}」不支持设置值`)
      if (fieldType(target) === 'CHECKBOX' && !Array.isArray(action.value)) {
        errors.push(`字段「${target.label}」的设置值必须是数组`)
      }
    }
  }
  return errors
}

defineExpose({ addRule, moveRule, removeRule, addAction, removeAction, ruleErrors })
</script>

<style scoped>
.re-root { display: flex; flex-direction: column; gap: var(--mfp-space-3); }
.re-card { border: 1px solid var(--mfp-color-border); border-radius: var(--mfp-radius-md); padding: var(--mfp-space-3); background: var(--mfp-color-bg-muted); }
.re-card--invalid { border-color: var(--mfp-color-danger-border); }
.re-card-head { display: flex; align-items: center; gap: var(--mfp-space-2); margin-bottom: var(--mfp-space-2); }
.re-card-title { font-size: var(--mfp-font-size-base); font-weight: var(--mfp-font-weight-semibold); }
.re-card-id { font-size: var(--mfp-font-size-xs); color: var(--mfp-color-text-tertiary); }
.re-spacer { flex: 1; }
.re-line { display: flex; align-items: center; gap: var(--mfp-space-2); margin-bottom: var(--mfp-space-2); flex-wrap: wrap; }
.re-action { padding-left: var(--mfp-space-4); }
.re-kw { font-size: var(--mfp-font-size-sm); color: var(--mfp-color-text-secondary); width: 18px; }
.re-field { width: 200px; }
.re-op { width: 130px; }
.re-value { width: 200px; }
.re-hint { font-size: var(--mfp-font-size-xs); color: var(--mfp-color-text-tertiary); }
.re-errors { padding-left: var(--mfp-space-4); }
.re-error { font-size: var(--mfp-font-size-xs); color: var(--mfp-color-danger); }
</style>
