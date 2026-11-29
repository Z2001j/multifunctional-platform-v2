<template>
  <div class="page-card">
    <div class="toolbar">
      <div style="display:flex;gap:10px">
        <el-input v-model="form.name" placeholder="表单名称" style="width:200px" />
        <el-input v-model="form.formKey" placeholder="表单标识 formKey" style="width:200px" :disabled="!!form.id" />
        <el-tag size="small" v-if="form.id">{{ form.status }} v{{ form.version }}</el-tag>
      </div>
      <div>
        <el-button @click="addControl(t)" v-for="t in CONTROL_TYPES" :key="t.type" size="small" style="margin-left:0;margin-right:6px">
          ＋ {{ t.label }}
        </el-button>
        <el-button @click="doSave" :loading="saving">保存</el-button>
        <el-button type="primary" @click="doPublish">发布</el-button>
      </div>
    </div>

    <div style="display:flex;gap:12px">
      <!-- 字段画布 -->
      <div class="fd-canvas">
        <el-empty v-if="!fields.length" description="点击上方按钮添加控件" :image-size="80" />
        <div v-for="(f, i) in fields" :key="f.key" class="fd-field" :class="{ selected: sel === i }" @click="sel = i">
          <div class="fd-label">
            {{ f.label }} <span style="color:#DC2626" v-if="f.required">*</span>
            <span class="fd-key mono">{{ f.type }} · {{ f.key }}</span>
          </div>
          <el-input v-if="f.type === 'TEXT' || f.type === 'AMOUNT'" v-model="f.defaultValue" disabled placeholder="运行时输入" />
          <el-input v-else-if="f.type === 'TEXTAREA'" type="textarea" disabled placeholder="运行时输入" />
          <el-select v-else-if="f.type === 'SELECT'" disabled style="width:100%" placeholder="运行时选择" />
          <el-select v-else-if="f.type === 'USER' || f.type === 'DEPT'" disabled style="width:100%" placeholder="运行时选择人员/部门" />
          <el-date-picker v-else-if="f.type === 'DATE'" disabled style="width:100%" placeholder="运行时选择日期" />
          <div v-else-if="f.type === 'ATTACHMENT'" class="muted">📎 附件上传（运行时）</div>
          <div class="fd-ops">
            <el-button text size="small" @click.stop="move(i, -1)">▲</el-button>
            <el-button text size="small" @click.stop="move(i, 1)">▼</el-button>
            <el-button text size="small" type="danger" @click.stop="fields.splice(i, 1)">✕</el-button>
          </div>
        </div>
      </div>

      <!-- 属性面板 -->
      <div class="fd-right" v-if="fields[sel]">
        <div style="font-weight:600;margin-bottom:10px">字段属性 · {{ fields[sel].label }}</div>
        <el-form label-width="70px" size="small">
          <el-form-item label="标签"><el-input v-model="fields[sel].label" /></el-form-item>
          <el-form-item label="标识 key"><el-input v-model="fields[sel].key" /></el-form-item>
          <el-form-item label="必填"><el-switch v-model="fields[sel].required" /></el-form-item>
          <el-form-item label="数值范围" v-if="fields[sel].type === 'AMOUNT'">
            <el-input-number v-model="fields[sel].min" :min="0" placeholder="最小" style="width:45%" />
            <el-input-number v-model="fields[sel].max" placeholder="最大" style="width:45%" />
          </el-form-item>
          <el-form-item label="选项" v-if="fields[sel].type === 'SELECT'">
            <el-input v-model="fields[sel].optionsStr" type="textarea" :rows="2" placeholder="每行一个选项" />
          </el-form-item>
          <el-form-item label="说明"><el-input v-model="fields[sel].tip" /></el-form-item>
        </el-form>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { formDetail, formSave, formPublish } from '../../api'

const route = useRoute()
const router = useRouter()
const form = reactive2()
const fields = ref<any[]>([])
const sel = ref(0)
const saving = ref(false)

function reactive2() {
  return ref<any>({ id: null, name: '', formKey: '', status: 'DRAFT', version: 1, schema: '' })
}
const formRef = form

const CONTROL_TYPES = [
  { type: 'TEXT', label: '单行文本' }, { type: 'TEXTAREA', label: '多行文本' },
  { type: 'AMOUNT', label: '金额' }, { type: 'DATE', label: '日期' },
  { type: 'SELECT', label: '下拉' }, { type: 'USER', label: '人员选择' },
  { type: 'DEPT', label: '部门选择' }, { type: 'ATTACHMENT', label: '附件' }
]

const move = (i: number, d: number) => {
  const j = i + d
  if (j < 0 || j >= fields.value.length) return
  ;[fields.value[i], fields.value[j]] = [fields.value[j], fields.value[i]]
}
const addControl = (t: any) => {
  fields.value.push({ key: t.type.toLowerCase() + '_' + Math.random().toString(36).slice(2, 5), label: t.label, type: t.type, required: false, optionsStr: '' })
  sel.value = fields.value.length - 1
}

const buildSchema = () => JSON.stringify({
  fields: fields.value.map(f => ({
    key: f.key, label: f.label, type: f.type, required: !!f.required,
    min: f.min, max: f.max,
    options: f.optionsStr ? f.optionsStr.split('\n').map((s: string) => s.trim()).filter(Boolean) : undefined,
    tip: f.tip
  }))
})

const load = async () => {
  if (!route.params.id) return
  const d: any = await formDetail(route.params.id)
  Object.assign(formRef.value, d)
  try { fields.value = JSON.parse(d.schema).fields || [] } catch { fields.value = [] }
}
const doSave = async () => {
  saving.value = true
  try {
    const payload = { name: formRef.value.name, formKey: formRef.value.formKey, schema: buildSchema() }
    if (formRef.value.id) {
      const d: any = await formSave(formRef.value.id, payload)
      formRef.value.status = d.status
      formRef.value.version = d.version
      if (d.id !== formRef.value.id) { formRef.value.id = d.id }
    } else {
      const d: any = await formCreate(payload)
      formRef.value.id = d.id
      formRef.value.status = d.status
    }
    ElMessage.success('已保存')
  } finally { saving.value = false }
}
const doPublish = async () => {
  if (!formRef.value.id) await doSave()
  await formPublish(formRef.value.id)
  formRef.value.status = 'PUBLISHED'
  ElMessage.success('已发布')
}

onMounted(load)
</script>

<style scoped>
.fd-canvas { flex: 1; border: 1px dashed #E5E7EB; border-radius: 6px; padding: 12px; background: #FAFBFC; min-height: 420px; }
.fd-field { background: #fff; border: 1px solid #E5E7EB; border-radius: 6px; padding: 10px 12px; margin-bottom: 10px; position: relative; cursor: pointer; }
.fd-field.selected { border-color: #2563EB; box-shadow: 0 0 0 2px rgba(37,99,235,.12); }
.fd-label { font-size: 13px; font-weight: 600; margin-bottom: 8px; }
.fd-key { color: #9CA3AF; font-size: 11px; margin-left: 6px; font-weight: 400; }
.fd-ops { position: absolute; right: 8px; top: 6px; }
.fd-right { width: 300px; border-left: 1px solid #E5E7EB; padding-left: 12px; flex-shrink: 0; }
</style>
