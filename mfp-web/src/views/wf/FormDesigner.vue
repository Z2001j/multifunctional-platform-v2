<template>
  <div class="page-card">
    <div class="toolbar">
      <div class="u-flex u-gap-10px u-items-center">
        <el-button text @click="goList">← 表单管理</el-button>
        <el-input v-model="form.name" placeholder="表单名称" class="u-w-200px" />
        <el-input v-model="form.formKey" placeholder="表单标识 formKey" class="u-w-200px" :disabled="!!form.id" />
        <el-tag size="small" v-if="form.id" :type="form.status === 'PUBLISHED' ? 'success' : 'warning'">
          {{ form.status === 'PUBLISHED' ? '已发布' : '草稿' }} v{{ form.version }}
        </el-tag>
        <span class="fd-cols-label">每行字段数</span>
        <el-input-number
          v-model="columns"
          :min="1"
          :max="4"
          size="small"
          controls-position="right"
          class="fd-cols-input"
          @change="columns = clampColumns(columns)"
        />
      </div>
      <div>
        <el-button @click="addControl(t)" v-for="t in CONTROL_TYPES" :key="t.type" size="small" class="u-ml-0 u-mr-6px">
          ＋ {{ t.label }}
        </el-button>
        <el-button @click="doSave" :loading="saving">{{ form.status === 'PUBLISHED' ? '保存为新版本' : '保存' }}</el-button>
        <el-button type="primary" @click="doPublish">发布</el-button>
      </div>
    </div>

    <el-alert
      v-if="form.status === 'PUBLISHED'"
      type="info" :closable="false" class="u-mb-3"
      title="当前为已发布版本（只读快照）。继续修改并保存会自动创建新版本草稿，再点「发布」即可发布新版本；已绑定旧版本的流程不受影响。"
    />
    <el-alert
      v-if="bindDefId"
      type="warning" :closable="false" class="u-mb-3"
      title="该表单发布后将自动绑定到当前流程定义。"
    />

    <div class="u-flex u-gap-3">
      <!-- 字段画布（与 FormRenderer 共用 gridStyle，1~4 列实时预览） -->
      <div class="fd-canvas-grid" :style="gridStyle(safeColumns)">
        <el-empty v-if="!fields.length" class="fd-empty" description="点击上方按钮添加控件" :image-size="80" />
        <div
          v-for="(f, i) in fields"
          :key="f.key"
          class="fd-field"
          :class="{ selected: sel === i, 'fd-field--full': f.span === 'full' }"
          @click="sel = i"
        >
          <div class="fd-label">
            {{ f.label }} <span class="u-text-danger" v-if="f.required">*</span>
            <span class="fd-key mono">{{ f.type }} · {{ f.key }}</span>
          </div>
          <el-input v-if="f.type === 'TEXT' || f.type === 'AMOUNT'" v-model="f.defaultValue" disabled placeholder="运行时输入" />
          <el-input v-else-if="f.type === 'TEXTAREA'" type="textarea" disabled placeholder="运行时输入" />
          <el-select v-else-if="f.type === 'SELECT'" disabled class="u-w-full" placeholder="运行时选择" />
          <el-radio-group v-else-if="f.type === 'RADIO'" disabled class="fd-options">
            <el-radio v-for="o in optionsOf(f)" :key="o" :value="o">{{ o }}</el-radio>
          </el-radio-group>
          <el-checkbox-group v-else-if="f.type === 'CHECKBOX'" :model-value="[]" disabled class="fd-options">
            <el-checkbox v-for="o in optionsOf(f)" :key="o" :value="o">{{ o }}</el-checkbox>
          </el-checkbox-group>
          <el-select v-else-if="f.type === 'USER' || f.type === 'DEPT'" disabled class="u-w-full" placeholder="运行时选择人员/部门" />
          <el-date-picker v-else-if="f.type === 'DATE'" disabled class="u-w-full" placeholder="运行时选择日期" />
          <div v-else-if="f.type === 'ATTACHMENT'" class="fd-attach">
            <span class="muted"><AppIcon name="Paperclip" class="u-mr-1" />附件上传</span>
            <span class="fd-attach-meta">
              {{ (f.acceptTypes && f.acceptTypes.length) ? f.acceptTypes.join('/') : '不限类型' }}
              · ≤{{ f.maxSizeMb ?? 20 }}MB
              · 最多 {{ f.maxCount ?? 5 }} 个
            </span>
          </div>
          <div class="fd-ops">
            <el-button text size="small" @click.stop="move(i, -1)"><AppIcon name="ArrowUp" /></el-button>
            <el-button text size="small" @click.stop="move(i, 1)"><AppIcon name="ArrowDown" /></el-button>
            <el-button text size="small" type="danger" @click.stop="removeField(i)"><AppIcon name="Close" /></el-button>
          </div>
        </div>
      </div>

      <!-- 属性面板 -->
      <div class="fd-right" v-if="fields[sel]">
        <div class="u-font-semibold u-mb-10px">字段属性 · {{ fields[sel].label }}</div>
        <FieldPropertyPanel :field="fields[sel]" />
      </div>
    </div>

    <!-- 联动规则 -->
    <div class="fd-rules">
      <div class="u-font-semibold u-mb-10px">联动规则（顺序执行，后覆盖前）</div>
      <RuleEditor v-model:rules="rules" :fields="fields" />
      <div class="fd-rule-hint">提示：规则只能作用于画布中已有的字段；被字段权限裁剪的字段在运行时不会参与求值。</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import AppIcon from '../../components/AppIcon.vue'
import FieldPropertyPanel from '../../components/FieldPropertyPanel.vue'
import RuleEditor from '../../components/RuleEditor.vue'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { formDetail, formCreate, formSave, formPublish, defBindForm } from '../../api'
import {
  clampColumns,
  coerceDefault,
  gridStyle,
  normalizeSchema,
  OPTION_FIELD_TYPES,
  VALUE_FIELD_TYPES,
  type FormField,
  type RuleDef
} from '../../utils/formSchema'

const route = useRoute()
const router = useRouter()
/** 从流程定义进入新建表单时携带的 defId：发布后回写流程定义的 formId */
const bindDefId = route.query.defId ? String(route.query.defId) : ''
const form = ref<any>({ id: null, name: '', formKey: '', status: 'DRAFT', version: 1, schema: '' })
const fields = ref<FormField[]>([])
const rules = ref<RuleDef[]>([])
const columns = ref(1)
const safeColumns = computed(() => clampColumns(columns.value))
const sel = ref(0)
const saving = ref(false)

const CONTROL_TYPES = [
  { type: 'TEXT', label: '单行文本' }, { type: 'TEXTAREA', label: '多行文本' },
  { type: 'AMOUNT', label: '金额' }, { type: 'DATE', label: '日期' },
  { type: 'SELECT', label: '下拉' }, { type: 'RADIO', label: '单选' },
  { type: 'CHECKBOX', label: '复选' }, { type: 'USER', label: '人员选择' },
  { type: 'DEPT', label: '部门选择' }, { type: 'ATTACHMENT', label: '附件' }
]

function optionsOf(field: FormField): string[] {
  const raw = field.optionsStr !== undefined ? field.optionsStr : (field.options || []).join('\n')
  return String(raw || '').split('\n').map((s: string) => s.trim()).filter(Boolean)
}

function move(index: number, delta: number): void {
  const target = index + delta
  if (target < 0 || target >= fields.value.length) return
  ;[fields.value[index], fields.value[target]] = [fields.value[target], fields.value[index]]
  sel.value = target
}

function removeField(index: number): void {
  fields.value.splice(index, 1)
  sel.value = Math.max(0, Math.min(sel.value, fields.value.length - 1))
}

function addControl(type: { type: string, label: string }): void {
  const field: FormField = {
    key: type.type.toLowerCase() + '_' + Math.random().toString(36).slice(2, 5),
    label: type.label,
    type: type.type,
    required: false,
    span: 'auto',
    options: [],
    optionsStr: '',
    defaultValue: undefined,
    placeholder: '',
    tip: ''
  }
  if (type.type === 'ATTACHMENT') {
    field.acceptTypes = []
    field.maxSizeMb = 20
    field.maxCount = 5
  }
  fields.value.push(field)
  sel.value = fields.value.length - 1
}

/** 输出 layout / fields(含新属性) / rules；旧字段属性 min/max/options/tip 全部保留 */
function buildSchema(): string {
  const builtFields = fields.value.map(f => {
    const out: any = {
      key: f.key,
      label: f.label,
      type: f.type,
      required: !!f.required,
      span: f.span === 'full' ? 'full' : 'auto',
      placeholder: f.placeholder || '',
      tip: f.tip || ''
    }
    if (OPTION_FIELD_TYPES.includes(f.type)) out.options = optionsOf(f)
    if (f.type === 'AMOUNT') {
      if (f.min !== undefined && f.min !== null && f.min !== '') out.min = Number(f.min)
      if (f.max !== undefined && f.max !== null && f.max !== '') out.max = Number(f.max)
    }
    if (VALUE_FIELD_TYPES.includes(f.type)
      && f.defaultValue !== undefined && f.defaultValue !== null && f.defaultValue !== '') {
      out.defaultValue = coerceDefault(f.defaultValue, f.type)
    }
    if (f.type === 'ATTACHMENT') {
      out.acceptTypes = Array.isArray(f.acceptTypes) ? f.acceptTypes : []
      out.maxSizeMb = typeof f.maxSizeMb === 'number' ? f.maxSizeMb : 20
      out.maxCount = typeof f.maxCount === 'number' ? f.maxCount : 5
    }
    return out
  })
  return JSON.stringify({
    layout: { columns: clampColumns(columns.value) },
    fields: builtFields,
    rules: rules.value
  })
}

const load = async () => {
  if (!route.params.id) return
  const data: any = await formDetail(route.params.id)
  Object.assign(form.value, data)
  // 后端 FormDefinition 实体字段为 schemaJson（非 schema），历史代码在此处取错字段导致表单恒为空
  const normalized = normalizeSchema(data.schemaJson)
  columns.value = normalized.layout.columns
  fields.value = normalized.fields
  rules.value = normalized.rules
  sel.value = 0
}

const goList = () => router.push('/wf/forms')

/** 保存后把地址栏同步为实际版本 id（新建、或已发布另存新版本后 id 会变化） */
const syncRoute = () => {
  if (form.value.id && String(route.params.id || '') !== String(form.value.id)) {
    router.replace(`/wf/form-designer/${form.value.id}`)
  }
}

const doSave = async () => {
  saving.value = true
  try {
    const wasPublished = form.value.status === 'PUBLISHED'
    const payload = { name: form.value.name, formKey: form.value.formKey, schemaJson: buildSchema() }
    if (form.value.id) {
      const data: any = await formSave(form.value.id, payload)
      form.value.status = data.status
      form.value.version = data.version
      if (data.id !== form.value.id) form.value.id = data.id
    } else {
      const data: any = await formCreate(payload)
      form.value.id = data.id
      form.value.status = data.status
      form.value.version = data.version
    }
    syncRoute()
    ElMessage.success(wasPublished ? `已保存为新版本草稿 v${form.value.version}` : '已保存')
  } finally {
    saving.value = false
  }
}

const doPublish = async () => {
  // 未保存 / 已发布版本继续修改：先保存（已发布会另存为新版本草稿）
  if (!form.value.id || form.value.status === 'PUBLISHED') await doSave()
  if (!form.value.id) return
  await formPublish(form.value.id)
  form.value.status = 'PUBLISHED'
  if (bindDefId) {
    try {
      await defBindForm(bindDefId, form.value.id)
      ElMessage.success('已发布并绑定到流程定义')
    } catch {
      ElMessage.warning('已发布，但绑定流程定义失败，请到流程定义中手动绑定')
    }
  } else {
    ElMessage.success('已发布')
  }
}

onMounted(load)
</script>

<style scoped>
.fd-cols-label { font-size: var(--mfp-font-size-sm); color: var(--mfp-color-text-secondary); }
.fd-cols-input { width: 110px; }
.fd-canvas-grid {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(var(--fr-cols), minmax(0, 1fr));
  grid-auto-flow: row dense;
  gap: 12px 16px;
  align-items: start;
  border: 1px dashed var(--mfp-color-border);
  border-radius: var(--mfp-radius-md);
  padding: var(--mfp-space-3);
  background: var(--mfp-color-bg-muted);
  min-height: 420px;
}
.fd-empty { grid-column: 1 / -1; }
.fd-field { min-width: 0; background: var(--mfp-color-bg-card); border: 1px solid var(--mfp-color-border); border-radius: var(--mfp-radius-md); padding: 10px 12px; position: relative; cursor: pointer; }
.fd-field--full { grid-column: 1 / -1; }
.fd-field.selected { border-color: var(--mfp-color-primary); box-shadow: var(--mfp-shadow-focus); }
.fd-label { font-size: 13px; font-weight: var(--mfp-font-weight-semibold); margin-bottom: var(--mfp-space-2); }
.fd-key { color: var(--mfp-color-text-tertiary); font-size: var(--mfp-font-size-xs); margin-left: var(--mfp-space-2); font-weight: var(--mfp-font-weight-normal); }
.fd-ops { position: absolute; right: var(--mfp-space-2); top: 4px; }
.fd-options { display: flex; flex-wrap: wrap; gap: var(--mfp-space-2); }
.fd-attach { display: flex; flex-direction: column; gap: var(--mfp-space-1); font-size: var(--mfp-font-size-sm); }
.fd-attach-meta { font-size: var(--mfp-font-size-xs); color: var(--mfp-color-text-tertiary); }
.fd-right { width: 300px; border-left: 1px solid var(--mfp-color-border); padding-left: var(--mfp-space-3); flex-shrink: 0; }
.fd-rules { margin-top: var(--mfp-space-4); border-top: 1px solid var(--mfp-color-border); padding-top: var(--mfp-space-4); }
.fd-rule-hint { margin-top: var(--mfp-space-2); font-size: var(--mfp-font-size-xs); color: var(--mfp-color-text-tertiary); }
.fd-canvas-grid :deep(.el-select),
.fd-canvas-grid :deep(.el-date-picker) { width: 100%; }
</style>
