<template>
  <div class="page-card">
    <div class="toolbar">
      <div style="display:flex;gap:10px;flex-wrap:wrap">
        <el-input v-model="query.name" placeholder="流程名称" style="width:160px" clearable />
        <el-input v-model="query.procKey" placeholder="流程标识" style="width:160px" clearable />
        <el-select v-model="query.status" placeholder="状态" style="width:110px" clearable>
          <el-option label="草稿" value="DRAFT" /><el-option label="已发布" value="PUBLISHED" /><el-option label="已下线" value="OFFLINE" />
        </el-select>
        <el-button type="primary" @click="load">查询</el-button>
      </div>
      <el-button type="primary" @click="openCreate" v-if="can('wf:def:create')">＋ 新建流程定义</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" stripe>
      <el-table-column prop="name" label="名称" min-width="130" />
      <el-table-column label="标识" min-width="130"><template #default="{ row }"><span class="mono">{{ row.procKey }}</span></template></el-table-column>
      <el-table-column label="业务分类" width="100">
        <template #default="{ row }"><el-tag size="small">{{ row.bizType }}</el-tag></template>
      </el-table-column>
      <el-table-column label="版本" width="70"><template #default="{ row }">v{{ row.version }}</template></el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'PUBLISHED' ? 'success' : row.status === 'DRAFT' ? 'warning' : 'info'">
            {{ { DRAFT: '草稿', PUBLISHED: '已发布', OFFLINE: '已下线' }[row.status] }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="publishedAt" label="发布时间" width="160" />
      <el-table-column label="操作" width="300" fixed="right">
        <template #default="{ row }">
          <el-button text type="primary" size="small" @click="$router.push(`/wf/designer/${row.id}`)">设计</el-button>
          <el-button text size="small" @click="openFormDesigner(row)" v-if="can('wf:def:create')">表单</el-button>
          <el-button text type="success" size="small" v-if="row.status === 'DRAFT' && can('wf:def:publish')" @click="doPublish(row)">发布</el-button>
          <el-button text type="danger" size="small" v-if="row.status === 'PUBLISHED' && can('wf:def:offline')" @click="doOffline(row)">下线</el-button>
          <el-button text size="small" @click="showVersions(row)">版本</el-button>
          <el-button text size="small" @click="openBindings(row)">绑定</el-button>
          <el-button text size="small" @click="doCopy(row)" v-if="can('wf:def:create')">复制</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination background layout="total, prev, pager, next" style="justify-content:flex-end;margin-top:12px"
                   :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />

    <!-- 新建 -->
    <el-dialog v-model="createDialog" title="新建流程定义" width="480" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="名称" required><el-input v-model="createForm.name" /></el-form-item>
        <el-form-item label="标识" required><el-input v-model="createForm.procKey" placeholder="如 purchase_apply" /></el-form-item>
        <el-form-item label="业务分类">
          <el-select v-model="createForm.bizType" style="width:100%">
            <el-option label="MANUAL 手动" value="MANUAL" /><el-option label="PURCHASE 采购" value="PURCHASE" />
            <el-option label="ADMIN 行政" value="ADMIN" /><el-option label="HR 人事" value="HR" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialog = false">取消</el-button>
        <el-button type="primary" @click="doCreate">创建并进入设计器</el-button>
      </template>
    </el-dialog>

    <!-- 发布确认（校验清单） -->
    <el-dialog v-model="publishDialog" title="发布前校验" width="600">
      <el-table :data="issues" size="small">
        <el-table-column label="校验项"><template #default="{ row }">{{ row.item }}</template></el-table-column>
        <el-table-column label="结果" width="80">
          <template #default="{ row }"><el-tag size="small" :type="row.level === 'ERROR' ? 'danger' : 'success'">{{ row.level === 'ERROR' ? '未通过' : '通过' }}</el-tag></template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="publishDialog = false">取消</el-button>
        <el-button type="primary" :disabled="!!issues.find(i => i.level === 'ERROR')" @click="doPublishFinal">确认发布</el-button>
      </template>
    </el-dialog>

    <!-- 版本历史 -->
    <el-dialog v-model="versionDialog" title="版本历史" width="640">
      <el-table :data="versions" size="small">
        <el-table-column label="版本" width="70"><template #default="{ row }">v{{ row.version }}</template></el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }"><el-tag size="small">{{ row.status }}</el-tag></template>
        </el-table-column>
        <el-table-column prop="publisherId" label="发布人" width="130" />
        <el-table-column prop="publishedAt" label="发布时间" width="160" />
        <el-table-column label="操作" width="130">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="$router.push(`/wf/designer/${row.id}`)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 元数据绑定 -->
    <el-dialog v-model="bindDialog" title="元数据绑定（表单字段 ↔ 业务表字段）" width="720" destroy-on-close>
      <el-table :data="bindings" size="small">
        <el-table-column label="表单字段">
          <template #default="{ row }"><el-input v-model="row.fieldKey" placeholder="fieldKey" /></template>
        </el-table-column>
        <el-table-column label="业务表">
          <template #default="{ row }"><el-input v-model="row.bizTable" placeholder="biz_table" /></template>
        </el-table-column>
        <el-table-column label="业务字段">
          <template #default="{ row }"><el-input v-model="row.bizColumn" placeholder="biz_column" /></template>
        </el-table-column>
        <el-table-column label="同步时机" width="150">
          <template #default="{ row }">
            <el-select v-model="row.syncMode">
              <el-option label="审批通过时" value="ON_APPROVE" /><el-option label="节点处理时" value="ON_NODE" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="" width="60">
          <template #default="{ row, $index }"><el-button text type="danger" @click="bindings.splice($index, 1)">✕</el-button></template>
        </el-table-column>
      </el-table>
      <el-button size="small" style="margin-top:8px" @click="bindings.push({ fieldKey: '', bizTable: '', bizColumn: '', syncMode: 'ON_APPROVE' })">＋ 添加绑定</el-button>
      <el-alert type="info" :closable="false" style="margin-top:8px"
                title="绑定随流程定义版本化；审批通过/节点处理时经 Kafka mfp-meta-sync 发布事件，由业务侧消费落库。" />
      <template #footer>
        <el-button @click="bindDialog = false">取消</el-button>
        <el-button type="primary" @click="saveBindings">保存绑定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRouter } from 'vue-router'
import {
  defPage, defCreate, defPublish, defOffline, defVersions, defCopy,
  defValidate, defBindings, defSaveBindings, defDetail
} from '../../api'
import { useAuthStore } from '../../stores/auth'

const authStore = useAuthStore()
const can = (code: string) => authStore.hasPerm(code)
const router = useRouter()

const query = reactive({ name: '', procKey: '', status: '', pageNum: 1, pageSize: 20 })
const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const createDialog = ref(false)
const publishDialog = ref(false)
const versionDialog = ref(false)
const bindDialog = ref(false)
const createForm = reactive<any>({})
const issues = ref<any[]>([])
const versions = ref<any[]>([])
const bindings = ref<any[]>([])
const bindTarget = ref<any>(null)
const publishTarget = ref<any>(null)

const load = async () => {
  loading.value = true
  try {
    const data: any = await defPage(query)
    rows.value = data.list
    total.value = data.total
  } finally { loading.value = false }
}
const openCreate = () => {
  Object.assign(createForm, { name: '', procKey: '', bizType: 'MANUAL' })
  createDialog.value = true
}
const doCreate = async () => {
  const defaultContent = JSON.stringify({
    nodes: [{ key: 'start', type: 'START', name: '发起' }, { key: 'end', type: 'END', name: '结束' }],
    flows: [{ from: 'start', to: 'end' }]
  })
  const d: any = await defCreate({ ...createForm, content: defaultContent })
  ElMessage.success('已创建')
  createDialog.value = false
  router.push(`/wf/designer/${d.id}`)
}
const doPublish = async (row: any) => {
  publishTarget.value = row
  const d: any = await defDetail(row.id)
  const res: any = await defValidate(d.content)
  issues.value = res.length ? res : [{ level: 'OK', item: '全部校验通过' }]
  publishDialog.value = true
}
const doPublishFinal = async () => {
  await defPublish(publishTarget.value.id)
  ElMessage.success('发布成功')
  publishDialog.value = false
  load()
}
const doOffline = async (row: any) => {
  await ElMessageBox.confirm('下线后停止新实例创建；在途实例继续按原版本走完。确认下线？', '下线流程', { type: 'warning' })
  await defOffline(row.id)
  ElMessage.success('已下线')
  load()
}
const doCopy = async (row: any) => {
  const d: any = await defCopy(row.id)
  ElMessage.success('已复制为新草稿')
  router.push(`/wf/designer/${d.id}`)
}
const showVersions = async (row: any) => {
  versions.value = await defVersions(row.id) as any
  versionDialog.value = true
}
const openFormDesigner = (row: any) => {
  const d: any = row.formId
  router.push(d ? `/wf/form-designer/${d}` : '/wf/form-designer')
}
const openBindings = async (row: any) => {
  bindTarget.value = row
  bindings.value = await defBindings(row.id) as any
  bindDialog.value = true
}
const saveBindings = async () => {
  await defSaveBindings(bindTarget.value.id, bindings.value.filter(b => b.fieldKey && b.bizTable && b.bizColumn))
  ElMessage.success('绑定已保存')
  bindDialog.value = false
}

onMounted(load)
</script>
