<template>
  <div v-if="renderFields.length === 0" class="fr-empty">
    <slot name="empty">{{ emptyText }}</slot>
  </div>
  <div v-else class="fr-grid" :style="gridStyle(columns)">
    <div
      v-for="f in renderFields"
      :key="f.key"
      class="fr-cell"
      :class="{ 'fr-cell--full': f.span === 'full' }"
    >
      <el-form-item :required="mode === 'edit' && requiredSet.has(f.key)" :prop="f.key">
        <template #label>
          <span class="fr-label-text">{{ f.label }}</span>
          <el-tooltip v-if="f.tip" :content="f.tip" placement="top">
            <el-icon class="fr-tip"><QuestionFilled /></el-icon>
          </el-tooltip>
        </template>

        <slot
          :name="`field-${f.key}`"
          :field="f"
          :value="modelValue[f.key]"
          :setValue="v => writeValue(f, v)"
          :mode="mode"
        >
          <!-- 只读态：统一纯文本（数组以「、」连接，与实例详情旧表现一致） -->
          <span v-if="mode === 'readonly'" class="fr-text">{{ displayValue(modelValue[f.key]) }}</span>

          <!-- AMOUNT / TEXT / TEXTAREA -->
          <el-input-number
            v-else-if="f.type === 'AMOUNT'"
            :model-value="modelValue[f.key]"
            :min="f.min"
            :max="f.max"
            :placeholder="f.placeholder"
            controls-position="right"
            class="fr-control"
            @update:model-value="v => writeValue(f, v)"
          />
          <el-input
            v-else-if="f.type === 'TEXT'"
            :model-value="modelValue[f.key]"
            :placeholder="f.placeholder"
            clearable
            @update:model-value="v => writeValue(f, v)"
          />
          <el-input
            v-else-if="f.type === 'TEXTAREA'"
            :model-value="modelValue[f.key]"
            type="textarea"
            :rows="3"
            :placeholder="f.placeholder"
            @update:model-value="v => writeValue(f, v)"
          />

          <!-- DATE -->
          <el-date-picker
            v-else-if="f.type === 'DATE'"
            :model-value="modelValue[f.key]"
            type="date"
            value-format="YYYY-MM-DD"
            :placeholder="f.placeholder || '选择日期'"
            class="fr-control"
            @update:model-value="v => writeValue(f, v)"
          />

          <!-- SELECT / RADIO / CHECKBOX -->
          <el-select
            v-else-if="f.type === 'SELECT'"
            :model-value="modelValue[f.key]"
            :placeholder="f.placeholder || '请选择'"
            clearable
            class="fr-control"
            @update:model-value="v => writeValue(f, v)"
          >
            <el-option v-for="o in f.options" :key="o" :label="o" :value="o" />
          </el-select>
          <el-radio-group
            v-else-if="f.type === 'RADIO'"
            :model-value="modelValue[f.key]"
            @update:model-value="v => writeValue(f, v)"
          >
            <el-radio v-for="o in f.options" :key="o" :value="o">{{ o }}</el-radio>
          </el-radio-group>
          <el-checkbox-group
            v-else-if="f.type === 'CHECKBOX'"
            :model-value="toArray(modelValue[f.key])"
            @update:model-value="v => writeValue(f, v)"
          >
            <el-checkbox v-for="o in f.options" :key="o" :value="o">{{ o }}</el-checkbox>
          </el-checkbox-group>

          <!-- ATTACHMENT：分片上传 / 列表 / 下载 -->
          <AttachmentField
            v-else-if="f.type === 'ATTACHMENT'"
            :field="f"
            :model-value="modelValue[f.key]"
            :readonly="mode === 'readonly'"
            @update:model-value="v => writeValue(f, v)"
          />

          <!-- USER / DEPT / 未知类型：运行时只读展示已有值 -->
          <span v-else class="fr-text">{{ displayValue(modelValue[f.key]) }}</span>
        </slot>
      </el-form-item>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { QuestionFilled } from '@element-plus/icons-vue'
import AttachmentField from './AttachmentField.vue'
import {
  coerceCheckbox,
  displayValue,
  gridStyle,
  normalizeSchema,
  type FormField
} from '../utils/formSchema'
import {
  effectiveRequiredKeys,
  useFormRules
} from '../composables/useFormRules'

const props = withDefaults(defineProps<{
  /** 兼容 schemaJson 字符串与后端已反序列化的 Map（修复 formSchema 被 safeJsonParse 吞掉的 P0 缺陷） */
  schema?: string | object
  /** 父级 reactive 对象：组件只写属性，不替换对象本身 */
  modelValue: Record<string, any>
  mode?: 'edit' | 'readonly'
  /** 显式权限键集；不传则取 Object.keys(modelValue)（服务端已补可见空字段 null） */
  visibleKeys?: string[]
  emptyText?: string
}>(), {
  schema: '{}',
  mode: 'edit',
  visibleKeys: undefined,
  emptyText: '本节点无需填写表单'
})

const emit = defineEmits<{
  (e: 'field-change', payload: { key: string, value: any }): void
  (e: 'effective-required-change', keys: string[]): void
}>()

const normalized = computed(() => normalizeSchema(props.schema))
const columns = computed(() => normalized.value.layout.columns)
const allowedKeys = computed<string[]>(() => props.visibleKeys ?? Object.keys(props.modelValue || {}))
const allowedSet = computed(() => new Set(allowedKeys.value))
const enabled = computed(() => props.mode === 'edit')

const rulesApi = useFormRules({
  schema: normalized,
  modelValue: props.modelValue,
  visibleKeys: allowedKeys,
  enabled,
  onEffectiveRequired: (keys: string[]) => emit('effective-required-change', keys)
})

const visibleSet = computed<Set<string>>(() => {
  const result = new Set<string>()
  for (const f of normalized.value.fields) {
    if (!allowedSet.value.has(f.key)) continue
    if (rulesApi.state.value.visible.get(f.key) === false) continue
    result.add(f.key)
  }
  return result
})

const requiredSet = computed<Set<string>>(() => {
  const eff = effectiveRequiredKeys(normalized.value, rulesApi.state.value, allowedSet.value)
  return new Set(eff)
})

/** 先按权限裁剪、再按联动隐藏，最后进 Grid —— 被裁剪字段不进 DOM、不占空列 */
const renderFields = computed<FormField[]>(() =>
  normalized.value.fields.filter(f => visibleSet.value.has(f.key))
)

function toArray(v: unknown): any[] {
  return coerceCheckbox(v)
}

/** 统一写入口：保持数组引用替换以触发响应式 watch */
function writeValue(field: FormField, value: unknown): void {
  if (props.mode === 'readonly') return
  const next = field.type === 'CHECKBOX' ? coerceCheckbox(value) : value
  props.modelValue[field.key] = next
  emit('field-change', { key: field.key, value: next })
}

/**
 * 按 defaultValue 预填 modelValue 中的 null/undefined 字段；
 * 只处理已存在于 modelValue 的键（不在其中的是被服务端裁剪掉的字段，绝不复活）。
 */
function applyDefaults(overwrite = false): void {
  if (props.mode === 'readonly') return
  for (const f of normalized.value.fields) {
    if (!Object.prototype.hasOwnProperty.call(props.modelValue, f.key)) continue
    const current = props.modelValue[f.key]
    if (overwrite || current === null || current === undefined) {
      if (f.defaultValue !== undefined && f.defaultValue !== null) {
        const value = f.type === 'CHECKBOX'
          ? coerceCheckbox(f.defaultValue)
          : f.defaultValue
        props.modelValue[f.key] = Array.isArray(value) ? [...value] : value
      }
    }
    if (f.type === 'CHECKBOX') {
      props.modelValue[f.key] = coerceCheckbox(props.modelValue[f.key])
    }
  }
  rulesApi.run()
}

function getState(): { visibleKeys: string[], hiddenKeys: string[], effectiveRequired: string[] } {
  const hidden = normalized.value.fields
    .filter(f => allowedSet.value.has(f.key) && rulesApi.state.value.visible.get(f.key) === false)
    .map(f => f.key)
  return {
    visibleKeys: [...visibleSet.value],
    hiddenKeys: hidden,
    effectiveRequired: [...requiredSet.value]
  }
}

function normalizedColumns(): number {
  return columns.value
}

defineExpose({ applyDefaults, getState, normalizedColumns })

</script>

<style scoped>
.fr-grid {
  display: grid;
  grid-template-columns: repeat(var(--fr-cols), minmax(0, 1fr));
  grid-auto-flow: row dense;
  gap: 12px 16px;
  align-items: start;
}
.fr-cell { min-width: 0; }
.fr-cell--full { grid-column: 1 / -1; }
.fr-grid :deep(.el-form-item) { margin-bottom: 12px; }
.fr-grid :deep(.el-select),
.fr-grid :deep(.el-date-picker),
.fr-grid :deep(.el-input-number),
.fr-control { width: 100%; }
.fr-label-text { vertical-align: middle; }
.fr-tip {
  margin-left: 4px;
  color: var(--mfp-color-text-tertiary);
  font-size: var(--mfp-font-size-sm);
  vertical-align: middle;
  cursor: help;
}
.fr-text {
  display: inline-block;
  min-height: var(--mfp-control-h-md);
  line-height: var(--mfp-control-h-md);
  color: var(--mfp-color-text-primary);
  word-break: break-all;
}
.fr-empty {
  padding: var(--mfp-space-6);
  text-align: center;
  color: var(--mfp-color-text-tertiary);
  font-size: var(--mfp-font-size-base);
}
</style>
