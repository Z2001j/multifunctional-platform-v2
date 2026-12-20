<template>
  <div class="page-card">
    <!-- 搜索区 -->
    <div class="toolbar-search">
      <el-input v-model="query.keyword" placeholder="姓名/工号/长短工号/手机号"  class="u-w-220px" clearable @keyup.enter="load" />
      <el-select v-model="query.status"  class="u-w-120px" clearable placeholder="状态">
        <el-option label="在职" value="ACTIVE" /><el-option label="待分配" value="WAIT_ASSIGN" /><el-option label="离职" value="RESIGNED" />
      </el-select>
      <el-select v-model="query.deptId"  class="u-w-180px" clearable placeholder="部门（含子部门）">
        <el-option v-for="d in flatDepts" :key="d.id" :label="d.label" :value="d.id" />
      </el-select>
      <el-button type="primary" @click="load">查询</el-button>
      <el-button @click="resetQuery">重置</el-button>
    </div>

    <!-- 工具栏 -->
    <div class="toolbar">
      <div>
        <el-button type="primary" @click="openCreate" v-if="can('emp:create')">＋ 新增员工</el-button>
        <el-button @click="$router.push('/org/import')"><AppIcon name="Download" class="u-mr-1" />导入导出</el-button>
        <el-button @click="$router.push('/org/change-no')"><AppIcon name="RefreshRight" class="u-mr-1" />批量换工号</el-button>
      </div>
    </div>

    <!-- 列表 -->
    <el-table empty-text="暂无数据" :data="rows" v-loading="loading" stripe>
      <el-table-column label="长工号" min-width="180">
        <template #default="{ row }"><span class="mono u-font-semibold">{{ row.longNo }}</span></template>
      </el-table-column>
      <el-table-column label="姓名（短工号）" min-width="150">
        <template #default="{ row }">{{ row.name }}（<span class="mono">{{ row.shortNo }}</span>）</template>
      </el-table-column>
      <el-table-column label="部门" min-width="140">
        <template #default="{ row }">{{ row.deptName || '— 待分配' }}</template>
      </el-table-column>
      <el-table-column prop="positionName" label="岗位" min-width="100" />
      <el-table-column prop="phone" label="手机号" width="130" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button text type="primary" size="small" @click="openDetail(row)">详情</el-button>
          <el-button text type="primary" size="small" v-if="row.status !== 'RESIGNED' && can('emp:update')" @click="openEdit(row)">编辑</el-button>
          <el-button text size="small" v-if="row.status === 'ACTIVE' && can('emp:change-no')" @click="openChangeNo(row)">换工号</el-button>
          <el-button text type="danger" size="small" v-if="row.status === 'RESIGNED' && can('emp:resign')" @click="cancelResign(row)">恢复在职</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination  class="u-justify-end u-mt-3" background layout="total, prev, pager, next"
                   :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />

    <!-- 新增/编辑抽屉 -->
    <el-drawer v-model="drawer" :title="editForm.empId ? '编辑员工' : '新增员工'" size="520px" destroy-on-close>
      <el-form :model="editForm" label-width="90px">
        <el-form-item label="姓名" required>
          <el-input v-model="editForm.name" :disabled="!!editForm.empId" />
          <div class="muted" v-if="editForm.empId">修改姓名需二次确认，长工号将重新计算</div>
        </el-form-item>
        <template v-if="!editForm.empId">
          <el-form-item label="出生年月"><el-date-picker v-model="editForm.birthDate" type="date" value-format="YYYY-MM-DD" /></el-form-item>
          <el-form-item label="地址"><el-input v-model="editForm.address" /></el-form-item>
        </template>
        <el-form-item label="手机号码"><el-input v-model="editForm.phone" placeholder="全平台唯一" /></el-form-item>
        <el-form-item label="邮箱"><el-input v-model="editForm.email" placeholder="全平台唯一" /></el-form-item>
        <el-form-item label="部门">
          <el-tree-select v-model="editForm.deptId" :data="deptTreeData" check-strictly  class="u-w-full" placeholder="选择部门" />
        </el-form-item>
        <el-form-item label="岗位">
          <el-select v-model="editForm.positionId"  class="u-w-full" clearable placeholder="选择岗位">
            <el-option v-for="p in posList" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="入职日期"><el-date-picker v-model="editForm.hireDate" type="date" value-format="YYYY-MM-DD" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="drawer = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-drawer>

    <!-- 录入成功结果 -->
    <el-dialog v-model="createdDialog" title="员工录入成功" width="520">
      <el-descriptions :column="1" border>
        <el-descriptions-item label="平台人员ID"><span class="mono">{{ created?.empId }}</span>（终身不变）</el-descriptions-item>
        <el-descriptions-item label="工号"><span class="mono">{{ created?.empNoDisplay }}</span></el-descriptions-item>
        <el-descriptions-item label="长工号"><span class="mono">{{ created?.longNo }}</span></el-descriptions-item>
        <el-descriptions-item label="短工号（账号）"><span class="mono">{{ created?.shortNo }}</span></el-descriptions-item>
        <el-descriptions-item label="初始密码"><span class="mono">{{ created?.initPassword }}</span>
          <el-tag type="warning" size="small"  class="u-ml-1">仅展示一次</el-tag></el-descriptions-item>
      </el-descriptions>
      <el-alert type="info" :closable="false"  class="u-mt-10px"
                title="首次登录将强制修改初始密码；短工号 = 姓氏拼音首字母 + 唯一工号，天然不会冲突。" />
      <template #footer>
        <el-button type="primary" @click="createdDialog = false">继续录入</el-button>
      </template>
    </el-dialog>

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailDrawer" title="员工详情" size="620px" destroy-on-close>
      <template v-if="detail">
        <div  class="u-flex u-items-center u-gap-14px u-mb-16px">
          <el-avatar :size="52"  class="u-bg-brand u-text-xl">{{ detail.name?.[0] }}</el-avatar>
          <div>
            <div  class="u-text-md u-font-bold">{{ detail.name }}
              <el-tag :type="statusType(detail.status)" size="small"  class="u-ml-1">{{ statusText(detail.status) }}</el-tag>
            </div>
            <div class="muted mono">{{ detail.longNo }} · 平台人员ID {{ detail.id }}</div>
          </div>
        </div>
        <el-tabs v-model="tab">
          <el-tab-pane label="基本信息" name="info">
            <el-descriptions :column="2" border>
              <el-descriptions-item label="姓名（短工号）">{{ detail.name }}（{{ detail.shortNo }}）</el-descriptions-item>
              <el-descriptions-item label="部门/岗位">{{ detail.deptName || '—' }} / {{ detail.positionName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="手机号">{{ detail.phone || '—' }}</el-descriptions-item>
              <el-descriptions-item label="邮箱">{{ detail.email || '—' }}</el-descriptions-item>
              <el-descriptions-item label="出生年月">{{ detail.birthDate || '—' }}</el-descriptions-item>
              <el-descriptions-item label="入职日期">{{ detail.hireDate || '—' }}</el-descriptions-item>
              <el-descriptions-item label="地址" :span="2">{{ detail.address || '—' }}</el-descriptions-item>
            </el-descriptions>
          </el-tab-pane>
          <el-tab-pane :label="`换号历史（${noHistoryList.length}）`" name="no">
            <el-table empty-text="暂无数据" :data="noHistoryList" size="small">
              <el-table-column label="旧工号 → 新工号">
                <template #default="{ row }"><span class="mono">{{ pad(row.oldEmpNo) }} → {{ pad(row.newEmpNo) }}</span></template>
              </el-table-column>
              <el-table-column prop="reason" label="原因" />
              <el-table-column prop="createdAt" label="时间" width="160" :formatter="dateTimeFormatter" />
            </el-table>
            <el-alert type="info" :closable="false"  class="u-mt-2"
                      title="换号记录不可删除；工号逐个递增且永不复用，旧短工号不会再被占用。" />
          </el-tab-pane>
          <el-tab-pane :label="`转岗历史（${transferList.length}）`" name="transfer">
            <el-table empty-text="暂无数据" :data="transferList" size="small">
              <el-table-column label="变更">
                <template #default="{ row }">{{ deptNameOf(row.oldDeptId) }} → {{ deptNameOf(row.newDeptId) }}</template>
              </el-table-column>
              <el-table-column prop="effectiveDate" label="生效日期" width="120" />
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </template>
    </el-drawer>

    <!-- 换工号对话框 -->
    <el-dialog v-model="changeNoDialog" title="换工号" width="520">
      <template v-if="target">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="当前工号"><span class="mono">{{ pad(target.empNo) }}</span></el-descriptions-item>
          <el-descriptions-item label="当前长工号"><span class="mono">{{ target.longNo }}</span></el-descriptions-item>
          <el-descriptions-item label="当前短工号（账号）"><span class="mono">{{ target.shortNo }}</span></el-descriptions-item>
        </el-descriptions>
        <el-form  class="u-mt-3" label-width="90px">
          <el-form-item label="新工号">
            <el-input v-model="changeNoForm.newEmpNo" placeholder="留空自动取下一个可用号" />
          </el-form-item>
          <el-alert v-if="previewNo" type="warning" :closable="false"
                    :title="`换号后：长工号 ${pinyinPreview} ${previewNo}　短工号 ${initialPreview}${previewNo}`" />
          <el-form-item label="换号原因" required  class="u-mt-3">
            <el-input v-model="changeNoForm.reason" type="textarea" />
          </el-form-item>
        </el-form>
        <el-alert type="error" :closable="false"
                  title="确认换号后旧工号将立即失效且不可再登录，相关权限与历史记录保持不变。换号记录将存档且不可删除。" />
      </template>
      <template #footer>
        <el-button @click="changeNoDialog = false">取消</el-button>
        <el-button type="danger" @click="doChangeNo">确认换号</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import AppIcon from '../../components/AppIcon.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  empPage, empCreate, empUpdate, empChangeNo, empResignCancel, empDetail,
  empNoHistory, empTransferHistory, deptTree, positions
} from '../../api'
import { useAuthStore } from '../../stores/auth'
import { dateTimeFormatter } from '../../utils/format'

const authStore = useAuthStore()
const can = (code: string) => authStore.hasPerm(code)

const query = reactive({ keyword: '', status: '', deptId: undefined as any, pageNum: 1, pageSize: 20 })
const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const drawer = ref(false)
const detailDrawer = ref(false)
const changeNoDialog = ref(false)
const createdDialog = ref(false)
const created = ref<any>(null)
const detail = ref<any>(null)
const target = ref<any>(null)
const tab = ref('info')
const noHistoryList = ref<any[]>([])
const transferList = ref<any[]>([])
const deptList = ref<any[]>([])
const posList = ref<any[]>([])
const editForm = reactive<any>({})
const changeNoForm = reactive<any>({ newEmpNo: '', reason: '' })

// 预览
const previewNo = computed(() => {
  const v = String(changeNoForm.newEmpNo || '').trim()
  return /^\d{1,8}$/.test(v) ? v.padStart(8, '0') : ''
})
const pinyinPreview = computed(() => {
  if (!target.value) return ''
  const py = target.value.namePinyin || ''
  return py
})
const initialPreview = computed(() => (target.value?.shortNo || 'z').charAt(0))

const flatDepts = computed(() => {
  const out: any[] = []
  const walk = (list: any[], depth: number) => {
    for (const d of list) {
      out.push({ id: d.id, label: '　'.repeat(depth - 1) + d.name })
      if (d.children?.length) walk(d.children, depth + 1)
    }
  }
  walk(deptTreeData.value, 1)
  return out
})
const deptTreeData = computed(() => decorate(deptList.value))
function decorate(list: any[]): any[] {
  return (list || []).map(d => ({ value: d.id, label: d.name, children: decorate(d.children || []) }))
}
const deptNameOf = (id: any) => flatDepts.value.find(d => d.id === id)?.label || '—'
const pad = (n: any) => String(n).padStart(8, '0')
const statusType = (s: string) => (s === 'ACTIVE' ? 'success' : s === 'WAIT_ASSIGN' ? 'warning' : 'info')
const statusText = (s: string) => ({ ACTIVE: '在职', WAIT_ASSIGN: '待分配', RESIGNED: '离职' } as any)[s] || s

const load = async () => {
  loading.value = true
  try {
    const data: any = await empPage(query)
    rows.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}
const resetQuery = () => {
  Object.assign(query, { keyword: '', status: '', deptId: undefined, pageNum: 1 })
  load()
}

const openCreate = () => {
  Object.assign(editForm, { empId: null, name: '', phone: '', email: '', deptId: undefined, positionId: undefined, birthDate: '', address: '', hireDate: '' })
  drawer.value = true
}
const openEdit = (row: any) => {
  Object.assign(editForm, row)
  drawer.value = true
}
const save = async () => {
  if (!editForm.name?.trim()) return ElMessage.warning('姓名必填')
  if (editForm.empId) {
    await empUpdate(editForm.empId, editForm)
    ElMessage.success('已保存')
    drawer.value = false
    load()
  } else {
    const data: any = await empCreate(editForm)
    created.value = data
    drawer.value = false
    createdDialog.value = true
    load()
  }
}

const openDetail = async (row: any) => {
  detail.value = await empDetail(row.id)
  noHistoryList.value = await empNoHistory(row.id) as any
  transferList.value = await empTransferHistory(row.id) as any
  tab.value = 'info'
  detailDrawer.value = true
}

const openChangeNo = (row: any) => {
  target.value = row
  changeNoForm.newEmpNo = ''
  changeNoForm.reason = ''
  changeNoDialog.value = true
}
const doChangeNo = async () => {
  if (!changeNoForm.reason?.trim()) return ElMessage.warning('换号原因必填')
  const newNo = String(changeNoForm.newEmpNo || '').trim()
  await empChangeNo(target.value.id, { newEmpNo: newNo ? Number(newNo) : null, reason: changeNoForm.reason })
  ElMessage.success('换号成功，旧短工号已失效')
  changeNoDialog.value = false
  load()
}

const cancelResign = async (row: any) => {
  await ElMessageBox.confirm(`确认为 ${row.name}（${row.longNo}）恢复在职？账号将重新启用。`, '撤销离职', { type: 'warning' })
  await empResignCancel(row.id)
  ElMessage.success('已恢复在职')
  load()
}

onMounted(async () => {
  load()
  deptList.value = await deptTree() as any
  posList.value = await positions() as any
})
</script>

<style scoped>
.toolbar-search { display: flex; gap: 10px; margin-bottom: 12px; flex-wrap: wrap; }
</style>
