<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="sendDialog = true" v-if="can('wf:survey:send')">＋ 创建并发送问卷</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" stripe>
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
      <el-table-column prop="instance.createdAt" label="发起时间" width="160" />
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <el-button text type="primary" size="small" @click="showStats(row.instance.id)">统计</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination background layout="total, prev, pager, next" style="justify-content:flex-end;margin-top:12px"
                   :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />

    <!-- 发送向导 -->
    <el-dialog v-model="sendDialog" title="创建并发送问卷" width="640" destroy-on-close>
      <el-steps :active="step" simple style="margin-bottom:14px">
        <el-step title="选择模板" /><el-step title="选择人群" /><el-step title="发送设置" />
      </el-steps>

      <div v-if="step === 0">
        <el-table :data="forms" size="small" highlight-current-row @current-change="row => sendForm.formId = row?.id">
          <el-table-column prop="name" label="表单模板" />
          <el-table-column prop="formKey" label="标识" />
          <el-table-column prop="status" label="状态" width="100" />
        </el-table>
        <div style="text-align:right;margin-top:10px">
          <el-button type="primary" :disabled="!sendForm.formId" @click="step = 1">下一步</el-button>
        </div>
      </div>

      <div v-else-if="step === 1">
        <el-tabs v-model="targetTab">
          <el-tab-pane label="按人员">
            <el-select v-model="sendForm.targets" multiple filterable remote :remote-method="searchEmp"
                       style="width:100%" placeholder="输入姓名或工号搜索后多选">
              <el-option v-for="e in empOptions" :key="e.id" :label="`${e.name}（${e.longNo}）`" :value="e.id" />
            </el-select>
          </el-tab-pane>
          <el-tab-pane label="按群组">
            <el-select v-model="groupIds" multiple style="width:100%" placeholder="选择群组（成员合并）">
              <el-option v-for="g in groups" :key="g.id" :label="`${g.name}（${g.type === 'RULE' ? '规则' : '手动'}）`" :value="g.id" />
            </el-select>
          </el-tab-pane>
        </el-tabs>
        <div style="text-align:right;margin-top:10px">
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
        <div style="text-align:right;margin-top:10px">
          <el-button @click="step = 1">上一步</el-button>
          <el-button type="primary" :loading="sending" @click="doSend">确认发送</el-button>
        </div>
      </div>
    </el-dialog>

    <!-- 统计 -->
    <el-dialog v-model="statsDialog" title="问卷统计" width="720" destroy-on-close>
      <template v-if="stats">
        <div style="display:flex;gap:20px;margin-bottom:14px;text-align:center">
          <div><div class="stat">{{ stats.total }}</div><div class="muted">发送</div></div>
          <div><div class="stat" style="color:#16A34A">{{ stats.submitted }}</div><div class="muted">已提交</div></div>
          <div><div class="stat" style="color:#D97706">{{ stats.rate }}%</div><div class="muted">提交率</div></div>
          <el-tag size="small" style="margin-top:14px">{{ stats.anonymous ? '匿名' : '实名' }}</el-tag>
        </div>
        <div v-for="(dist, field) in stats.choiceStats" :key="field" style="margin-bottom:12px">
          <div style="font-weight:600;font-size:13px">{{ field }}</div>
          <div v-for="(cnt, opt) in dist" :key="opt" style="display:flex;align-items:center;gap:8px;font-size:12px">
            <span style="width:120px">{{ opt }}</span>
            <el-progress :percentage="Math.round(cnt * 100 / Math.max(stats.submitted, 1))" :stroke-width="8" style="flex:1" />
            <span>{{ cnt }}</span>
          </div>
        </div>
        <div v-if="stats.openAnswers?.length">
          <div style="font-weight:600;font-size:13px;margin-top:10px">开放意见</div>
          <div v-for="(a, i) in stats.openAnswers" :key="i" class="todo-row" style="padding:6px 0;border-bottom:1px dashed #eee;font-size:13px">
            <span class="muted mono" style="width:110px">{{ a.empId || '匿名' }}</span>
            <span>{{ a.answer }}</span>
          </div>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { surveySend, surveyList, surveyStats, formList, groupList, groupResolve, empSearch } from '../../api'
import { useAuthStore } from '../../stores/auth'

const authStore = useAuthStore()
const can = (code: string) => authStore.hasPerm(code)

const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ pageNum: 1, pageSize: 20 })
const sendDialog = ref(false)
const step = ref(0)
const forms = ref<any[]>([])
const groups = ref<any[]>([])
const groupIds = ref<any[]>([])
const empOptions = ref<any[]>([])
const sending = ref(false)
const statsDialog = ref(false)
const stats = ref<any>(null)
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
const resolveGroups = async () => {
  for (const gid of groupIds.value) {
    try {
      const members: any = await groupResolve(gid)
      sendForm.targets.push(...(members || []).filter((m: string) => !sendForm.targets.includes(m)))
    } catch { /* ignore */ }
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
  statsDialog.value = true
}

onMounted(load)
</script>

<style scoped>
.stat { font-size: 26px; font-weight: 700; }
</style>
