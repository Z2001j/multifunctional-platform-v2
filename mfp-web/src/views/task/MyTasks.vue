<template>
  <div class="page-card">
    <el-tabs v-model="tab" @tab-change="onTabChange">
      <el-tab-pane label="我的待办" name="todo">
        <el-table empty-text="暂无数据" :data="rows" v-loading="loading" stripe>
          <el-table-column label="任务" min-width="260">
            <template #default="{ row }">
              <b>{{ row.nodeName }}</b>
              <div class="muted">{{ row.instanceTitle || row.instanceId }}</div>
            </template>
          </el-table-column>
          <el-table-column label="发起人" width="110">
            <template #default="{ row }">{{ row.initiatorName || '—' }}</template>
          </el-table-column>
          <el-table-column prop="createdAt" label="到达时间" width="160" :formatter="dateTimeFormatter" />
          <el-table-column label="时限" width="160">
            <template #default="{ row }"><span :style="row.deadline && row.deadline < now ? 'color:var(--mfp-color-danger)' : ''">{{ fmtDateTime(row.deadline) }}</span></template>
          </el-table-column>
          <el-table-column label="催办" width="80">
            <template #default="{ row }">{{ row.urgeCount }} 次</template>
          </el-table-column>
          <el-table-column label="操作" width="150" fixed="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="$router.push(`/todo/detail/${row.id}`)">处理</el-button>
              <el-button text size="small" @click="openInstancePage(row.instanceId)">流程单</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
      <el-tab-pane label="已办" name="done">
        <el-table empty-text="暂无数据" :data="rows" v-loading="loading" stripe>
          <el-table-column label="任务" min-width="260">
            <template #default="{ row }">
              <b>{{ row.nodeName }}</b>
              <div class="muted">{{ row.instanceTitle || row.instanceId }}</div>
            </template>
          </el-table-column>
          <el-table-column label="发起人" width="110">
            <template #default="{ row }">{{ row.initiatorName || '—' }}</template>
          </el-table-column>
          <el-table-column label="我的动作" width="110">
            <template #default="{ row }">
              <el-tag size="small" :type="actionType(row)">{{ actionLabel(row) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="opinion" label="处理意见" min-width="160" show-overflow-tooltip />
          <el-table-column prop="finishedAt" label="处理时间" width="160" :formatter="dateTimeFormatter" />
          <el-table-column label="操作" width="90" fixed="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="openInstancePage(row.instanceId)">详情</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
      <el-tab-pane label="我发起的" name="initiated">
        <el-table empty-text="暂无数据" :data="instances" v-loading="loading" stripe>
          <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
          <el-table-column label="业务分类" width="100">
            <template #default="{ row }">{{ bizTypeLabel(row.bizType) }}</template>
          </el-table-column>
          <el-table-column label="当前节点" width="120">
            <template #default="{ row }">{{ row.currentNodeName || (row.status === 'COMPLETED' ? '已办结' : '—') }}</template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="createdAt" label="发起时间" width="160" :formatter="dateTimeFormatter" />
          <el-table-column label="操作" width="170" fixed="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="openInstancePage(row.id)">进度</el-button>
              <el-button text size="small" v-if="row.status === 'RUNNING'" @click="doUrge(row)">催办</el-button>
              <el-button text type="danger" size="small" v-if="row.status === 'RUNNING'" @click="doRecall(row)">撤回</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
      <el-tab-pane label="抄送我的" name="cc">
        <el-table empty-text="暂无数据" :data="instances" v-loading="loading" stripe>
          <el-table-column prop="title" label="标题" min-width="200" show-overflow-tooltip />
          <el-table-column label="发起人" width="130">
            <template #default="{ row }">{{ row.initiatorName || row.initiatorId || '—' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="createdAt" label="时间" width="160" :formatter="dateTimeFormatter" />
          <el-table-column label="操作" width="90" fixed="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="openInstancePage(row.id)">查看</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>
    <el-pagination background layout="total, prev, pager, next"  class="u-justify-end u-mt-3"
                   :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { todoPage, donePage, ccPage, instanceInitiated, instanceUrge, instanceRecall } from '../../api'
import { dateTimeFormatter, fmtDateTime } from '../../utils/format'
import { openInstancePage } from '../../utils/nav'

const route = useRoute()
const router = useRouter()

/** 菜单路径 → tab（后端菜单 /todo/done 等 4 项） */
const PATH_TAB: Record<string, string> = {
  '/todo': 'todo',
  '/todo/done': 'done',
  '/todo/initiated': 'initiated',
  '/todo/cc': 'cc',
}
/** tab → 菜单路径（切换 tab 时同步地址栏） */
const TAB_PATH: Record<string, string> = {
  todo: '/todo', done: '/todo/done', initiated: '/todo/initiated', cc: '/todo/cc',
}
const tabFromPath = (p: string) => PATH_TAB[p] || 'todo'

const tab = ref(tabFromPath(route.path))

watch(() => route.path, (p) => {
  const next = tabFromPath(p)
  if (next !== tab.value) {
    tab.value = next
    query.pageNum = 1
    load()
  }
})

const onTabChange = (name: any) => {
  const path = TAB_PATH[String(name)]
  if (path && route.path !== path) router.replace(path)
  // 切页签回到第 1 页，否则会停留在上一个页签的页码上而显示为空
  query.pageNum = 1
  load()
}
const rows = ref<any[]>([])
const instances = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ pageNum: 1, pageSize: 20 })
const now = Date.now()

const load = async () => {
  loading.value = true
  try {
    if (tab.value === 'todo') {
      const d: any = await todoPage(query); rows.value = d.list; total.value = d.total
    } else if (tab.value === 'done') {
      const d: any = await donePage(query); rows.value = d.list; total.value = d.total
    } else if (tab.value === 'initiated') {
      // 必须用「我发起的」专用接口：instanceAll 是管理员的全部实例，普通员工无权也不该看到
      const d: any = await instanceInitiated(query); instances.value = d.list; total.value = d.total
    } else {
      const d: any = await ccPage(query); instances.value = d.list; total.value = d.total
    }
  } finally { loading.value = false }
}

const bizTypeLabel = (type: string) => ({ MANUAL: '手动发起', SURVEY: '问卷' } as Record<string, string>)[type] || type || '—'
const statusLabel = (status: string) =>
  ({ RUNNING: '运行中', COMPLETED: '已办结', TERMINATED: '已撤单', CANCELLED: '已作废' } as Record<string, string>)[status] || status
const statusType = (status: string) => status === 'RUNNING' ? 'primary' : status === 'COMPLETED' ? 'success' : 'info'
/** 退回与驳回的任务状态相同，服务端已按轨迹标出 action；没有 action 时按状态兜底 */
const actionLabel = (row: any) => ({
  RETURN: '退回', REJECT: '驳回', TRANSFER: '转审', AGREED: '同意', REJECTED: '驳回', TRANSFERRED: '转审'
} as Record<string, string>)[row.action || row.status] || row.status
const actionType = (row: any) => row.action === 'RETURN' ? 'warning'
  : (row.action || row.status) === 'AGREED' ? 'success' : (row.action || row.status) === 'REJECTED' || row.action === 'REJECT' ? 'danger' : 'info'

const doUrge = async (row: any) => {
  const n: any = await instanceUrge(row.id)
  ElMessage.success(`已催办 ${n} 人`)
}
const doRecall = async (row: any) => {
  try {
    await instanceRecall(row.id)
    ElMessage.success('已撤回')
    load()
  } catch { /* 撤回失败由后端给出原因 */ }
}

onMounted(load)
</script>
