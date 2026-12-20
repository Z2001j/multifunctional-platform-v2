<template>
  <div class="page-card">
    <el-tabs v-model="tab" @tab-change="load">
      <el-tab-pane label="转岗记录" name="transfer">
        <div class="toolbar u-justify-end">
          <el-button type="primary" @click="openTransfer" v-if="can('emp:transfer')">员工转岗</el-button>
        </div>
        <el-table empty-text="暂无数据" :data="transfers" v-loading="loading" stripe>
          <el-table-column label="员工" min-width="140">
            <template #default="{ row }">{{ row.empName || row.empId }}</template>
          </el-table-column>
          <el-table-column label="变更" min-width="320">
            <template #default="{ row }">
              {{ row.oldDeptName || '—' }} / {{ row.oldPositionName || '—' }}
              → <b>{{ row.newDeptName || '—' }} / {{ row.newPositionName || '—' }}</b>
            </template>
          </el-table-column>
          <el-table-column prop="effectiveDate" label="生效日期" width="120" />
          <el-table-column label="操作人" width="120">
            <template #default="{ row }">{{ row.operatorName || row.operatorId || '—' }}</template>
          </el-table-column>
          <el-table-column prop="createdAt" label="时间" width="170" :formatter="dateTimeFormatter" />
        </el-table>
        <el-pagination background layout="total, prev, pager, next"  class="u-justify-end u-mt-3"
                       :total="transferTotal" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="loadTransfers" />
      </el-tab-pane>
      <el-tab-pane label="离职记录" name="resign">
        <div class="toolbar u-justify-end">
          <el-button type="danger" plain @click="openResign" v-if="can('emp:resign')">离职处理</el-button>
        </div>
        <el-table empty-text="暂无数据" :data="resigned" v-loading="loading" stripe>
          <el-table-column label="员工" min-width="170">
            <template #default="{ row }">{{ row.name }}<div class="muted mono">{{ row.longNo }}</div></template>
          </el-table-column>
          <el-table-column prop="leaveDate" label="离职日期" width="120" />
          <el-table-column prop="leaveReason" label="原因" />
          <el-table-column label="状态" width="90">
            <template #default><el-tag type="info" size="small">已离职</el-tag></template>
          </el-table-column>
          <el-table-column label="操作" width="110" fixed="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="doCancel(row)" v-if="can('emp:resign')">撤销离职</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 转岗对话框 -->
    <el-dialog v-model="transferDialog" title="员工转岗" width="560" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="员工">
          <el-select v-model="transferForm.empId" filterable remote :remote-method="searchEmp"  class="u-w-full" placeholder="输入姓名或工号搜索">
            <el-option v-for="e in empOptions" :key="e.empId" :label="`${e.name}（${e.longNo}）`" :value="e.empId" />
          </el-select>
        </el-form-item>
        <el-form-item label="新部门">
          <el-tree-select v-model="transferForm.newDeptId" :data="deptTreeData" check-strictly  class="u-w-full" />
        </el-form-item>
        <el-form-item label="新岗位">
          <el-select v-model="transferForm.newPositionId"  class="u-w-full">
            <el-option v-for="p in posList" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="生效日期"><el-date-picker v-model="transferForm.effectiveDate" type="date" value-format="YYYY-MM-DD" /></el-form-item>
      </el-form>
      <el-alert type="info" :closable="false" title="转岗仅变更部门与岗位，工号、登录账号与权限保持不变；变更将记录到转岗历史。" />
      <template #footer>
        <el-button @click="transferDialog = false">取消</el-button>
        <el-button type="primary" @click="doTransfer">确认转岗</el-button>
      </template>
    </el-dialog>

    <!-- 离职处理 -->
    <el-dialog v-model="resignDialog" title="离职处理" width="560" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="员工">
          <el-select v-model="resignForm.empId" filterable remote :remote-method="searchEmp"  class="u-w-full" placeholder="输入姓名或工号搜索">
            <el-option v-for="e in empOptions" :key="e.empId" :label="`${e.name}（${e.longNo}）`" :value="e.empId" />
          </el-select>
        </el-form-item>
        <el-form-item label="离职日期"><el-date-picker v-model="resignForm.leaveDate" type="date" value-format="YYYY-MM-DD" /></el-form-item>
        <el-form-item label="离职原因">
          <el-select v-model="resignForm.reason"  class="u-w-full">
            <el-option label="个人原因" value="个人原因" /><el-option label="合同到期" value="合同到期" /><el-option label="组织调整" value="组织调整" />
          </el-select>
        </el-form-item>
        <el-alert v-if="needPolicy" type="warning" :closable="false"  class="u-mb-3"
                  title="该员工存在未办结待办，请选择处理方式：" />
        <template v-if="needPolicy">
          <el-radio-group v-model="resignForm.taskPolicy"  class="u-ml-90px">
            <el-radio value="TRANSFER">转交给指定人员</el-radio>
            <el-radio value="TERMINATE">终止其流程单</el-radio>
          </el-radio-group>
          <el-form-item v-if="resignForm.taskPolicy === 'TRANSFER'" label="转交人">
            <el-select v-model="resignForm.targetEmpId" filterable remote :remote-method="searchEmp"  class="u-w-full" placeholder="输入姓名或工号搜索">
              <el-option v-for="e in empOptions.filter(x => x.empId !== resignForm.empId)" :key="e.empId" :label="`${e.name}（${e.longNo}）`" :value="e.empId" />
            </el-select>
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="resignDialog = false">取消</el-button>
        <el-button type="danger" @click="doResign">下一步（确认离职）</el-button>
      </template>
    </el-dialog>

    <!-- 二次确认 -->
    <el-dialog v-model="confirmDialog" title="确认离职操作" width="480" destroy-on-close>
      <el-alert type="error" :closable="false"
                title="离职后：登录账号立即停用不可再登录；档案与历史数据保留，可撤销恢复；未办结流程单按所选方式处理。" />
      <el-form label-width="140px"  class="u-mt-14px">
        <el-form-item label="请输入「确认」以继续"><el-input v-model="confirmWord" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="confirmDialog = false">取消</el-button>
        <el-button type="danger" :disabled="confirmWord !== '确认'" @click="doResignFinal">确认离职</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { empPage, empTransfer, empResign, empResignCancel, empTodoCount, deptTree, positions, empSearch, transferRecords } from '../../api'
import { useAuthStore } from '../../stores/auth'
import { dateTimeFormatter } from '../../utils/format'

const authStore = useAuthStore()
const can = (code: string) => authStore.hasPerm(code)
const tab = ref('transfer')
const loading = ref(false)
const transfers = ref<any[]>([])
const transferTotal = ref(0)
const query = reactive({ pageNum: 1, pageSize: 20 })
const resigned = ref<any[]>([])
const deptList = ref<any[]>([])
const posList = ref<any[]>([])
const empOptions = ref<any[]>([])

const transferDialog = ref(false)
const resignDialog = ref(false)
const confirmDialog = ref(false)
const confirmWord = ref('')
const transferForm = reactive<any>({ empId: '', newDeptId: undefined, newPositionId: undefined, effectiveDate: '' })
const resignForm = reactive<any>({ empId: '', leaveDate: '', reason: '个人原因', taskPolicy: '', targetEmpId: '' })
const needPolicy = ref(false)

const deptTreeData = computed(() => decorate(deptList.value))
function decorate(list: any[]): any[] {
  return (list || []).map(d => ({ value: d.id, label: d.name, children: decorate(d.children || []) }))
}

const searchEmp = async (kw: string) => {
  if (!kw) return
  empOptions.value = await empSearch(kw) as any
}

/** 转岗记录：全公司分页（服务端已带姓名/部门/岗位名），不再逐个员工聚合 */
const loadTransfers = async () => {
  const d: any = await transferRecords(query)
  transfers.value = d.list
  transferTotal.value = d.total
}
const loadResigned = async () => {
  resigned.value = (await empPage({ pageNum: 1, pageSize: 50, status: 'RESIGNED' })).list
}
const load = async () => {
  loading.value = true
  try {
    if (tab.value === 'transfer') await loadTransfers()
    else await loadResigned()
  } finally {
    loading.value = false
  }
}

const openTransfer = () => {
  Object.assign(transferForm, { empId: '', newDeptId: undefined, newPositionId: undefined, effectiveDate: '' })
  empOptions.value = []
  transferDialog.value = true
}
const doTransfer = async () => {
  if (!transferForm.empId || !transferForm.newDeptId) return ElMessage.warning('请选择员工与新部门')
  await empTransfer(transferForm.empId, transferForm)
  ElMessage.success('转岗成功，不影响工号与权限')
  transferDialog.value = false
  load()
}

const openResign = () => {
  Object.assign(resignForm, { empId: '', leaveDate: '', reason: '个人原因', taskPolicy: '', targetEmpId: '' })
  needPolicy.value = false
  empOptions.value = []
  resignDialog.value = true
}
/** 第一步只做预检：有待办时要求选择处理方式，通过后进入二次确认；这里不执行离职 */
const doResign = async () => {
  if (!resignForm.empId || !resignForm.leaveDate) return ElMessage.warning('请选择员工与离职日期')
  const pending = Number(await empTodoCount(resignForm.empId)) || 0
  needPolicy.value = pending > 0
  if (needPolicy.value) {
    if (!resignForm.taskPolicy) return ElMessage.warning(`该员工有 ${pending} 个未办结待办，请选择处理方式`)
    if (resignForm.taskPolicy === 'TRANSFER' && !resignForm.targetEmpId) return ElMessage.warning('请选择转交人')
  }
  confirmWord.value = ''
  confirmDialog.value = true
}
const doResignFinal = async () => {
  await empResign(resignForm.empId, resignForm)
  ElMessage.success('离职处理完成，账号已停用')
  confirmDialog.value = false
  resignDialog.value = false
  load()
}
const doCancel = async (row: any) => {
  try {
    await ElMessageBox.confirm(`恢复「${row.name}」的在职状态与登录账号？`, '撤销离职', { type: 'warning' })
  } catch { return }
  await empResignCancel(row.id)
  ElMessage.success('已撤销离职')
  loadResigned()
}

onMounted(load)
</script>
