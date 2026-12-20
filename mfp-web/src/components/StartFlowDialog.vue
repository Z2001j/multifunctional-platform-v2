<template>
  <el-dialog
    :model-value="modelValue"
    title="发起流程"
    width="640"
    destroy-on-close
    @update:model-value="v => emit('update:modelValue', v)"
  >
    <div v-loading="startLoading">
      <el-form label-width="90px">
        <el-form-item label="流程">
          <!-- 指定了 procKey：只读展示流程名，不允许手输标识 -->
          <span v-if="startForm.procKey && lockedProc" class="start-proc">{{ startForm.procName || startForm.procKey }}</span>
          <!-- 未指定流程 / 快捷入口进入：从已发布流程中选择（仍是选择，不是手输） -->
          <el-select v-else v-model="startForm.procKey" placeholder="请选择流程" filterable class="u-w-full"
                     @change="onPickProc">
            <el-option v-for="d in startDefs" :key="d.id" :label="`${d.name}（${d.procKey}）`" :value="d.procKey" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题">
          <el-input v-model="startForm.title" maxlength="80" clearable
                    placeholder="留空将自动生成「流程名 + 时间」" />
        </el-form-item>
      </el-form>

      <!-- 加载失败：可读错误 + 重试，不白屏 -->
      <ErrorState v-if="startError" :error="startError" size="sm" @retry="loadStartSchema" />

      <template v-else-if="startForm.procKey">
        <div class="start-title">表单填写</div>
        <el-form label-width="110px" class="start-form-area">
          <FormRenderer
            ref="renderer"
            :schema="startSchema"
            :model-value="startForm.formData"
            mode="edit"
            empty-text="该流程未绑定表单，可直接提交"
            @effective-required-change="keys => startRequiredCount = keys.length"
          />
        </el-form>
        <div v-if="startRequiredCount" class="muted start-hint">共 {{ startRequiredCount }} 项必填，提交时由服务端统一复核。</div>
      </template>
      <EmptyState v-else-if="!startDefs.length" size="sm" icon="CircleCheck" text="暂无可发起的流程"
                  hint="请先在流程管理中发布流程定义" />
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="startSubmitting"
                 :disabled="startLoading || !!startError || !startForm.procKey" @click="doStart">提交</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { nextTick, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { startInstance, defPage, formList } from '../api'
import EmptyState from './EmptyState.vue'
import ErrorState from './ErrorState.vue'
import FormRenderer from './FormRenderer.vue'
import { toAppError, type AppError } from '../utils/error'
import { fmtDateTime } from '../utils/format'
import { normalizeSchema } from '../utils/formSchema'

const props = withDefaults(defineProps<{
  modelValue: boolean
  /** 指定流程标识（常用流程 widget 传入）：只读展示、不允许改 */
  procKey?: string
  /** 流程名称（只读展示用） */
  procName?: string
}>(), { procKey: '', procName: '' })

const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void
  (e: 'success'): void
}>()

const startForm = reactive({
  procKey: '',
  procName: '',
  title: '',
  /** 表单值：保持对象引用稳定（FormRenderer 内部持有该引用，只写属性不替换对象） */
  formData: {} as Record<string, any>
})
const startSchema = ref<string | object>('{}')
const startDefs = ref<any[]>([])
const startLoading = ref(false)
const startError = ref<AppError | null>(null)
const startSubmitting = ref(false)
const startRequiredCount = ref(0)
const renderer = ref<InstanceType<typeof FormRenderer> | null>(null)
/** 是否锁定流程（由外部指定 procKey 时只读展示） */
const lockedProc = ref(false)

/** 原地清空表单值（保持 formData 对象引用不变，FormRenderer 内部持有该引用） */
const resetStartFormData = () => {
  for (const k of Object.keys(startForm.formData)) delete startForm.formData[k]
  startRequiredCount.value = 0
}

/** 按 schema 字段建骨架（null / 空数组），随后由 renderer.applyDefaults() 预填 defaultValue */
const seedStartFormData = (schema: string | object) => {
  const { fields } = normalizeSchema(schema)
  const data = startForm.formData
  for (const f of fields) {
    data[f.key] = f.type === 'CHECKBOX' ? [] : null
  }
}

/**
 * 按流程定义绑定的 formId 反查 formKey，再取该 formKey 下**最高版本**的 schemaJson。
 * 与后端实例详情口径一致（formKey + version DESC LIMIT 1），保证发起页与详情页看到同一份最新表单。
 */
const resolveLatestFormSchema = (formId: any, forms: any[]): string | object | null => {
  const bound = forms.find((f: any) => f && String(f.id) === String(formId))
  const formKey = bound?.formKey
  if (!formKey) return null
  const versions = forms.filter((f: any) => f && f.formKey === formKey)
  if (!versions.length) return null
  const latest = versions
    .slice()
    .sort((a: any, b: any) => Number(b?.version ?? 0) - Number(a?.version ?? 0))[0]
  return latest?.schemaJson ?? latest?.schema ?? '{}'
}

/** 按 procKey 取流程绑定表单的 schema：defPage → formId → formList 取最高版本 schemaJson */
const loadStartSchema = async () => {
  const procKey = startForm.procKey
  if (!procKey) return
  startLoading.value = true
  startError.value = null
  startSchema.value = '{}'
  resetStartFormData()
  try {
    const page: any = await defPage({ procKey, status: 'PUBLISHED', pageNum: 1, pageSize: 20 })
    // 后端 procKey 是 like 匹配：优先取同 procKey 下版本最高的已发布定义
    const candidates: any[] = (page?.list || []).filter((d: any) => d && d.procKey === procKey)
    const pool = candidates.length ? candidates : (page?.list || [])
    const def = pool
      .slice()
      .sort((a: any, b: any) => Number(b?.version ?? 0) - Number(a?.version ?? 0))[0]
    if (!def) {
      startError.value = {
        kind: 'business', code: null,
        message: `流程 ${procKey} 未发布或不存在，暂时无法发起`, raw: null
      }
      return
    }
    if (def.name) startForm.procName = String(def.name)
    if (!def.formId) return // 未绑定表单：schema 空态，允许直接提交
    const allForms: any = await formList()
    const forms: any[] = Array.isArray(allForms) ? allForms : (allForms?.list || [])
    const raw = resolveLatestFormSchema(def.formId, forms)
    if (raw == null) return // 表单已不存在：保持空态，允许直接提交
    startSchema.value = raw
    seedStartFormData(raw)
    await nextTick()
    renderer.value?.applyDefaults()
  } catch (e) {
    startError.value = toAppError(e)
  } finally {
    startLoading.value = false
  }
}

/** 未指定 procKey：加载已发布流程供选择（同 procKey 只保留最高版本） */
const loadStartDefs = async () => {
  try {
    const page: any = await defPage({ status: 'PUBLISHED', pageNum: 1, pageSize: 100 })
    const latest = new Map<string, any>()
    for (const d of (page?.list || []) as any[]) {
      if (!d?.procKey) continue
      const prev = latest.get(d.procKey)
      if (!prev || Number(d.version ?? 0) > Number(prev.version ?? 0)) latest.set(d.procKey, d)
    }
    startDefs.value = [...latest.values()]
  } catch (e) {
    startDefs.value = []
  }
}

/** 下拉选择流程后重新加载该流程的表单 */
const onPickProc = async (procKey: string) => {
  const def = startDefs.value.find((d: any) => d.procKey === procKey)
  startForm.procName = String(def?.name || procKey || '')
  startForm.title = ''
  await loadStartSchema()
}

/** 标题兜底：用户留空时用「流程名 + 时间」，避免提交空标题被后端拒绝 */
const buildFallbackTitle = () =>
  `${startForm.procName || startForm.procKey} ${fmtDateTime(new Date())}`

const doStart = async () => {
  if (startSubmitting.value) return
  if (!startForm.procKey) {
    ElMessage.warning('请先选择流程')
    return
  }
  const title = (startForm.title || '').trim() || buildFallbackTitle()
  startSubmitting.value = true
  try {
    await startInstance({
      procKey: startForm.procKey,
      title,
      formData: { ...startForm.formData }
    })
    ElMessage.success('已提交，待办已生成')
    emit('update:modelValue', false)
    emit('success')
  } catch (e) {
    // 失败提示由 http 拦截器统一弹出，弹窗保持打开以便修正后重提
  } finally {
    startSubmitting.value = false
  }
}

/** 弹窗打开时初始化：外部指定流程则只读展示，否则加载可发起流程列表 */
watch(() => props.modelValue, async open => {
  if (!open) return
  lockedProc.value = !!String(props.procKey || '').trim()
  startForm.procKey = String(props.procKey || '').trim()
  startForm.procName = String(props.procName || '').trim()
  startForm.title = ''
  startSchema.value = '{}'
  startError.value = null
  resetStartFormData()
  if (!startForm.procKey) await loadStartDefs()
  await loadStartSchema()
})
</script>

<style scoped>
/* 发起流程弹窗：流程名只读展示 / 表单区 / 必填提示 */
.start-proc { color: var(--mfp-color-text-primary); font-weight: 600; }
.start-title { font-size: 13px; font-weight: 600; margin: 4px 0 10px; padding-left: 8px; border-left: 3px solid var(--mfp-color-primary); }
.start-form-area { max-width: 100%; }
.start-hint { font-size: var(--mfp-font-size-xs); margin-top: -4px; }
</style>
