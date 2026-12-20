<template>
  <el-form v-if="field" label-width="82px" size="small">
    <el-form-item label="标签">
      <el-input v-model="field.label" />
    </el-form-item>
    <el-form-item label="标识 key">
      <el-input v-model="field.key" />
    </el-form-item>
    <el-form-item label="必填">
      <el-switch v-model="field.required" />
    </el-form-item>
    <el-form-item label="独占一行">
      <el-switch :model-value="field.span === 'full'" @update:model-value="v => onSpan(v)" />
      <span class="fp-hint">开启后跨整行</span>
    </el-form-item>

    <el-form-item label="数值范围" v-if="field.type === 'AMOUNT'">
      <el-input-number v-model="field.min" :min="0" controls-position="right" placeholder="最小" class="fp-half" />
      <el-input-number v-model="field.max" :min="0" controls-position="right" placeholder="最大" class="fp-half" />
    </el-form-item>

    <el-form-item label="选项" v-if="isOptionType(field.type)">
      <el-input v-model="field.optionsStr" type="textarea" :rows="3" placeholder="每行一个选项" />
    </el-form-item>

    <el-form-item label="默认值" v-if="isValueType(field.type)">
      <el-select
        v-if="field.type === 'CHECKBOX'"
        :model-value="checkboxDefault"
        multiple
        class="fp-full"
        placeholder="可多选"
        @update:model-value="v => onDefaultValue(v)"
      >
        <el-option v-for="o in field.options || []" :key="o" :label="o" :value="o" />
      </el-select>
      <el-select
        v-else-if="field.type === 'SELECT' || field.type === 'RADIO'"
        :model-value="field.defaultValue"
        clearable
        class="fp-full"
        placeholder="请选择"
        @update:model-value="v => onDefaultValue(v)"
      >
        <el-option v-for="o in field.options || []" :key="o" :label="o" :value="o" />
      </el-select>
      <el-input-number
        v-else-if="field.type === 'AMOUNT'"
        :model-value="field.defaultValue"
        controls-position="right"
        class="fp-full"
        @update:model-value="v => onDefaultValue(v)"
      />
      <el-date-picker
        v-else-if="field.type === 'DATE'"
        :model-value="field.defaultValue"
        type="date"
        value-format="YYYY-MM-DD"
        class="fp-full"
        @update:model-value="v => onDefaultValue(v)"
      />
      <el-input
        v-else
        :model-value="field.defaultValue"
        placeholder="运行时预填值"
        @update:model-value="v => onDefaultValue(v)"
      />
    </el-form-item>

    <el-form-item label="附件配置" v-if="field.type === 'ATTACHMENT'">
      <div class="fp-attach">
        <div class="fp-attach-row">
          <span class="fp-attach-label">允许类型</span>
          <el-select
            :model-value="field.acceptTypes || []"
            multiple
            filterable
            allow-create
            default-first-option
            collapse-tags
            collapse-tags-tooltip
            placeholder="留空不限，可输入扩展名"
            class="fp-full"
            @update:model-value="v => onAttachment('acceptTypes', v)"
          >
            <el-option v-for="t in ATTACHMENT_TYPE_PRESETS" :key="t" :label="t" :value="t" />
          </el-select>
        </div>
        <div class="fp-attach-row">
          <span class="fp-attach-label">单文件上限(MB)</span>
          <el-input-number
            :model-value="field.maxSizeMb ?? 20"
            :min="1"
            :max="500"
            controls-position="right"
            class="fp-full"
            @update:model-value="v => onAttachment('maxSizeMb', v)"
          />
        </div>
        <div class="fp-attach-row">
          <span class="fp-attach-label">最多文件数</span>
          <el-input-number
            :model-value="field.maxCount ?? 5"
            :min="1"
            :max="50"
            controls-position="right"
            class="fp-full"
            @update:model-value="v => onAttachment('maxCount', v)"
          />
        </div>
        <div class="fp-hint">类型填写扩展名（如 .pdf、.docx、.png），不区分大小写。</div>
      </div>
    </el-form-item>

    <el-form-item label="占位提示">
      <el-input v-model="field.placeholder" placeholder="输入框内灰色提示文案" />
    </el-form-item>
    <el-form-item label="字段说明">
      <el-input v-model="field.tip" type="textarea" :rows="2" placeholder="标签后问号悬停展示" />
    </el-form-item>
  </el-form>
  <el-empty v-else description="请先选择一个字段" :image-size="50" />
</template>

<script setup lang="ts">
import { computed } from 'vue'
import {
  coerceCheckbox,
  isValueType,
  OPTION_FIELD_TYPES,
  type FormField
} from '../utils/formSchema'

const props = defineProps<{
  field: FormField | null
}>()

function isOptionType(type: string): boolean {
  return OPTION_FIELD_TYPES.includes(type)
}

const checkboxDefault = computed<any[]>({
  get: () => coerceCheckbox(props.field?.defaultValue),
  set: (values: any[]) => {
    if (props.field) props.field.defaultValue = [...values]
  }
})

/** 独占一行开关：full ↔ auto */
function onSpan(value: unknown): void {
  if (!props.field) return
  props.field.span = value === true ? 'full' : 'auto'
}

/** 默认值写入（CHECKBOX 强制数组引用） */
function onDefaultValue(value: unknown): void {
  if (!props.field) return
  props.field.defaultValue = props.field.type === 'CHECKBOX' ? coerceCheckbox(value) : value
}

/** 附件字段配置（acceptTypes / maxSizeMb / maxCount） */
const ATTACHMENT_TYPE_PRESETS = ['.pdf', '.doc', '.docx', '.xls', '.xlsx', '.ppt', '.pptx', '.txt', '.png', '.jpg', '.jpeg', '.zip']

function onAttachment(key: 'acceptTypes' | 'maxSizeMb' | 'maxCount', value: unknown): void {
  if (!props.field) return
  if (key === 'acceptTypes') {
    props.field.acceptTypes = Array.isArray(value) ? value.map(v => String(v).trim()).filter(Boolean) : []
  } else {
    props.field[key] = typeof value === 'number' && Number.isFinite(value) ? value : undefined
  }
}

defineExpose({ onSpan, onDefaultValue, onAttachment })
</script>

<style scoped>
.fp-hint { margin-left: 8px; font-size: var(--mfp-font-size-xs); color: var(--mfp-color-text-tertiary); }
.fp-half { width: 46%; }
.fp-full { width: 100%; }
.fp-attach { width: 100%; }
.fp-attach-row { margin-bottom: var(--mfp-space-2); }
.fp-attach-label { display: block; margin-bottom: var(--mfp-space-1); font-size: var(--mfp-font-size-xs); color: var(--mfp-color-text-secondary); }
.fp-attach .fp-hint { margin-left: 0; line-height: 1.5; }
</style>
