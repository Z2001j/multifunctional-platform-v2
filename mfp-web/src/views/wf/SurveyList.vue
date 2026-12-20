<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openSend" v-if="can('wf:survey:send')">＋ 创建并发送问卷</el-button>
    </div>

    <el-table empty-text="暂无数据" :data="rows" v-loading="loading" stripe>
      <el-table-column prop="instance.title" label="问卷标题" min-width="180" />
      <el-table-column label="发送/已提交" width="120">
        <template #default="{ row }">{{ row.total }} / {{ row.submitted }}</template>
      </el-table-column>
      <el-table-column label="提交率" width="100">
        <template #default="{ row }"><el-progress :percentage="row.rate" :stroke-width="8" /></template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="row.instance.status === 'RUNNING' ? 'primary' : 'info'">
            {{ row.instance.status === 'RUNNING' ? '进行中' : '已截止' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="instance.createdAt" label="发起时间" width="160" :formatter="dateTimeFormatter" />
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <el-button text type="primary" size="small" @click="showStats(row.instance.id)">统计</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination background layout="total, prev, pager, next"  class="u-justify-end u-mt-3"
                   :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />

    <!-- 发送向导 -->
    <el-dialog v-model="sendDialog" title="创建并发送问卷" width="640" destroy-on-close>
      <el-steps :active="step" simple  class="u-mb-14px">
        <el-step title="选择模板" /><el-step title="选择人群" /><el-step title="发送设置" />
      </el-steps>

      <div v-if="step === 0">
          <el-table empty-text="暂无已发布的表单，请先到「表单管理」发布表单" :data="forms" size="small" highlight-current-row v-loading="formsLoading" @current-change="row => sendForm.formId = row?.id">
          <el-table-column prop="name" label="表单模板" />
          <el-table-column prop="formKey" label="标识" />
          <el-table-column prop="version" label="版本" width="70" />
          <el-table-column label="操作" width="90">
            <template #default="{ row }">
              <el-button text size="small" @click.stop="showPreview(row.id)">预览表单</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div  class="u-text-right u-mt-10px">
          <el-button type="primary" :disabled="!sendForm.formId" @click="step = 1">下一步</el-button>
        </div>
      </div>

      <div v-else-if="step === 1">
        <el-tabs v-model="targetTab">
          <el-tab-pane label="按人员">
            <el-select v-model="sendForm.targets" multiple filterable remote :remote-method="searchEmp"
                        class="u-w-full" placeholder="输入姓名或工号搜索后多选">
              <el-option v-for="e in empOptions" :key="e.empId" :label="`${e.name}（${e.longNo}）`" :value="e.empId" />
            </el-select>
          </el-tab-pane>
          <el-tab-pane label="按群组">
            <el-select v-model="groupIds" multiple  class="u-w-full" placeholder="选择群组（成员合并）">
              <el-option v-for="g in groups" :key="g.id" :label="`${g.name}（${g.type === 'RULE' ? '规则' : '手动'}）`" :value="g.id" />
            </el-select>
          </el-tab-pane>
        </el-tabs>
        <div  class="u-text-right u-mt-10px">
          <el-button @click="step = 0">上一步</el-button>
          <el-button type="primary" :disabled="sendForm.targets.length === 0 && groupIds.length === 0" @click="resolveGroups">下一步</el-button>
        </div>
      </div>

      <div v-else>
        <el-form label-width="90px">
          <el-form-item label="问卷标题"><el-input v-model="sendForm.title" /></el-form-item>
          <el-form-item label="截止时间"><el-date-picker v-model="sendForm.deadline" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" /></el-form-item>
          <el-form-item label="匿名"><el-switch v-model="sendForm.anonymous" /></el-form-item>
        </el-form>
        <el-alert type="info" :closable="false" :title="`将向 ${sendForm.targets.length} 人发送问卷，生成待办并通知。`" />
        <div  class="u-text-right u-mt-10px">
          <el-button @click="step = 1">上一步</el-button>
          <el-button type="primary" :loading="sending" @click="doSend">确认发送</el-button>
        </div>
      </div>
    </el-dialog>

    <!-- 统计 -->
    <el-dialog v-model="statsDialog" title="问卷统计" width="720" destroy-on-close>
      <template v-if="stats">
        <div  class="u-flex u-gap-20px u-mb-14px u-text-center">
          <div><div class="stat">{{ stats.total }}</div><div class="muted">发送</div></div>
          <div><div class="stat u-text-success">{{ stats.submitted }}</div><div class="muted">已提交</div></div>
          <div><div class="stat u-text-warning">{{ stats.rate }}%</div><div class="muted">提交率</div></div>
          <el-tag size="small"  class="u-mt-14px">{{ stats.anonymous ? '匿名' : '实名' }}</el-tag>
        </div>
        <div v-for="(dist, field) in stats.choiceStats" :key="field"  class="u-mb-3">
          <div  class="u-font-semibold u-text-13px">{{ stats.fieldLabels?.[field] || field }}</div>
          <div v-for="(cnt, opt) in dist" :key="opt"  class="u-flex u-items-center u-gap-8px u-text-sm">
            <span  class="u-w-120px">{{ opt }}</span>
            <el-progress :percentage="Math.round(cnt * 100 / Math.max(stats.submitted, 1))" :stroke-width="8"  class="u-flex-1" />
            <span>{{ cnt }}</span>
          </div>
        </div>
        <div v-if="stats.openAnswers?.length">
          <div  class="u-font-semibold u-text-13px u-mt-10px">开放意见</div>
          <div v-for="(a, i) in stats.openAnswers" :key="i" class="todo-row u-p-6px-0 u-bb-1px-dashed-heee u-text-13px">
            <span class="muted u-w-110px">{{ a.empId ? names.of(a.empId) : '匿名' }}</span>
            <span>{{ a.answer }}</span>
          </div>
        </div>
      </template>
    </el-dialog>

    <!-- 表单模板只读预览（真实问卷填写在 TaskDetail，复用同一 FormRenderer） -->
    <el-dialog v-model="previewDialog" title="表单预览" width="760" destroy-on-close>
      <el-form label-width="110px" class="preview-area">
        <FormRenderer
          :schema="previewSchema"
          :model-value="previewForm"
          :visible-keys="previewKeys"
          mode="readonly"
          empty-text="该表单暂无字段"
        />
      </el-form>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { surveySend, surveyList, surveyStats, formList, formDetail, groupList, groupResolve, empSearch } from '../../api'
import { useAuthStore } from '../../stores/auth'
import { useNamesStore } from '../../stores/names'
import FormRenderer from '../../components/FormRenderer.vue'
import { normalizeSchema } from '../../utils/formSchema'
import { dateTimeFormatter } from '../../utils/format'

const authStore = useAuthStore()
const names = useNamesStore()
const can = (code: string) => authStore.hasPerm(code)

const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ pageNum: 1, pageSize: 20 })
const sendDialog = ref(false)
const step = ref(0)
const forms = ref<any[]>([])
const formsLoading = ref(false)
const groups = ref<any[]>([])
const groupIds = ref<any[]>([])
const empOptions = ref<any[]>([])
const sending = ref(false)
const statsDialog = ref(false)
const stats = ref<any>(null)
const previewDialog = ref(false)
const previewSchema = ref<string | object>('{}')
const previewForm = reactive<Record<string, any>>({})
const previewKeys = ref<string[]>([])
const targetTab = ref('user')
const sendForm = reactive<any>({ formId: null, title: '', targets: [], deadline: '', anonymous: false })

const load = async () => {
  loading.value = true
  try {
    const d: any = await surveyList(query)
    rows.value = d.list
    total.value = d.total
  } finally { loading.value = false }
}
const searchEmp = async (kw: string) => {
  if (!kw) return
  empOptions.value = await empSearch(kw) as any
}
/** 打开发送向导时才加载模板：只列已发布表单，同一标识保留最新版本（此前模板列表从未加载，恒为空） */
const openSend = async () => {
  step.value = 0
  targetTab.value = 'user'
  Object.assign(sendForm, { formId: null, title: '', targets: [], deadline: '', anonymous: false })
  groupIds.value = []
  empOptions.value = []
  formsLoading.value = true
  try {
    const all: any[] = await formList() as any
    const latest = new Map<string, any>()
    for (const f of all || []) {
      if (f.status !== 'PUBLISHED') continue
      const cur = latest.get(f.formKey)
      if (!cur || (f.version ?? 0) > (cur.version ?? 0)) latest.set(f.formKey, f)
    }
    forms.value = [...latest.values()]
  } finally {
    formsLoading.value = false
  }
  sendDialog.value = true
}
const resolveGroups = async () => {
  for (const gid of groupIds.value) {
    try {
      const members: any = await groupResolve(gid)
      sendForm.targets.push(...(members || []).filter((m: string) => !sendForm.targets.includes(m)))
    } catch { /* 群组可能已解散或无成员，跳过该群组并继续解析其余目标 */ }
  }
  step.value = 2
}
const doSend = async () => {
  if (!sendForm.title) return ElMessage.warning('请填写问卷标题')
  sending.value = true
  try {
    await surveySend(sendForm)
    ElMessage.success('问卷已发送，待办与通知已生成')
    sendDialog.value = false
    step.value = 0
    load()
  } finally { sending.value = false }
}
const showStats = async (id: string) => {
  stats.value = await surveyStats(id)
  await names.ensure((stats.value.openAnswers || []).map((a: any) => a.empId))
  statsDialog.value = true
}
/** 发送向导内预览选中模板：只读复用 FormRenderer，不改变任何出参契约 */
const showPreview = async (formId: string) => {
  if (!formId) return
  const detail: any = await formDetail(formId)
  const normalized = normalizeSchema(detail.schema)
  previewSchema.value = normalized.raw as string | object
  Object.keys(previewForm).forEach(key => delete previewForm[key])
  previewKeys.value = normalized.fields.map(f => f.key)
  previewDialog.value = true
}

onMounted(load)
</script>

<style scoped>
.stat { font-size: 26px; font-weight: 700; }
.preview-area { max-width: 900px; }
</style>
