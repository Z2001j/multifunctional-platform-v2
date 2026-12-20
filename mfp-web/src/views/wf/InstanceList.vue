<template>
  <div class="page-card">
    <div class="toolbar">
      <div  class="u-flex u-gap-10px">
        <el-input v-model="query.title" placeholder="单据标题"  class="u-w-180px" clearable />
        <el-select v-model="query.status" placeholder="状态"  class="u-w-120px" clearable>
          <el-option label="运行中" value="RUNNING" /><el-option label="已办结" value="COMPLETED" />
          <el-option label="已撤单" value="TERMINATED" />
        </el-select>
        <el-select v-model="query.bizType" placeholder="业务分类"  class="u-w-120px" clearable>
          <el-option label="MANUAL" value="MANUAL" /><el-option label="PURCHASE" value="PURCHASE" />
        </el-select>
        <el-button type="primary" @click="load">查询</el-button>
      </div>
      <el-button type="primary" plain @click="startVisible = true">
        <AppIcon name="Plus" class="u-mr-1" />发起流程
      </el-button>
    </div>
    <el-table empty-text="暂无数据" :data="rows" v-loading="loading" stripe>
      <el-table-column label="实例ID" width="180">
        <template #default="{ row }"><a class="mono link-id" href="javascript:void(0)" @click="openInstancePage(row.id)">{{ row.id }}</a></template>
      </el-table-column>
      <el-table-column prop="title" label="标题" min-width="160" />
      <el-table-column label="发起人" width="130"><template #default="{ row }"><span class="mono">{{ row.initiatorId }}</span></template></el-table-column>
      <el-table-column prop="bizType" label="业务分类" width="100" />
      <el-table-column label="当前节点" width="120"><template #default="{ row }">{{ row.currentNode || '—' }}</template></el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'RUNNING' ? 'primary' : row.status === 'COMPLETED' ? 'success' : 'info'">
            {{ { RUNNING: '运行中', COMPLETED: '已办结', TERMINATED: '已撤单' }[row.status] }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="发起时间" width="160" :formatter="dateTimeFormatter" />
      <el-table-column label="操作" width="170" fixed="right">
        <template #default="{ row }">
          <el-button text type="primary" size="small" @click="openInstancePage(row.id)">详情</el-button>
          <el-button text size="small" v-if="row.status === 'RUNNING' && can('wf:instance:urge')" @click="doUrge(row)">催办</el-button>
          <el-button text type="danger" size="small" v-if="row.status === 'RUNNING' && can('wf:instance:terminate')" @click="doTerminate(row)">撤单</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination background layout="total, prev, pager, next"  class="u-justify-end u-mt-3"
                   :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />

    <el-dialog v-model="terminateDialog" title="撤单" width="460" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="撤单原因" required><el-input v-model="terminateReason" type="textarea" /></el-form-item>
      </el-form>
      <el-alert type="error" :closable="false" title="实例终止，全部待办作废，通知发起人与处理人。" />
      <template #footer>
        <el-button @click="terminateDialog = false">取消</el-button>
        <el-button type="danger" @click="doTerminateFinal">确认撤单</el-button>
      </template>
    </el-dialog>

    <!-- 发起流程：与工作台共用同一弹窗，不指定 procKey 时由组件加载已发布流程供选择 -->
    <StartFlowDialog v-model="startVisible" @success="onStartSuccess" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { instanceAll, instanceUrge, instanceTerminate } from '../../api'
import { useAuthStore } from '../../stores/auth'
import AppIcon from '../../components/AppIcon.vue'
import StartFlowDialog from '../../components/StartFlowDialog.vue'
import { dateTimeFormatter } from '../../utils/format'
import { openInstancePage } from '../../utils/nav'

const authStore = useAuthStore()
const can = (code: string) => authStore.hasPerm(code)
const query = reactive({ title: '', status: '', bizType: '', pageNum: 1, pageSize: 20 })
const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const terminateDialog = ref(false)
const terminateReason = ref('')
const terminateTarget = ref<any>(null)
/** 发起流程弹窗开关 */
const startVisible = ref(false)
/** 发起成功后刷新列表（新实例出现在最前） */
const onStartSuccess = () => { void load() }

const load = async () => {
  loading.value = true
  try {
    const data: any = await instanceAll(query)
    rows.value = data.list
    total.value = data.total
  } finally { loading.value = false }
}
const doUrge = async (row: any) => {
  const n: any = await instanceUrge(row.id)
  ElMessage.success(`已向 ${n} 位处理人发送催办`)
}
const doTerminate = (row: any) => {
  terminateTarget.value = row
  terminateReason.value = ''
  terminateDialog.value = true
}
const doTerminateFinal = async () => {
  if (!terminateReason.value.trim()) return ElMessage.warning('撤单原因必填')
  await instanceTerminate(terminateTarget.value.id, terminateReason.value)
  ElMessage.success('已撤单')
  terminateDialog.value = false
  load()
}

onMounted(load)
</script>

<style scoped>
.link-id { color: var(--mfp-color-primary); cursor: pointer; }
.link-id:hover { text-decoration: underline; }
</style>
