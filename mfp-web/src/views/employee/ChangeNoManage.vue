<template>
  <div class="page-card">
    <div class="toolbar">
      <div>
        <el-button type="primary" @click="openSingle" v-if="can('emp:change-no')"><AppIcon name="RefreshRight" class="u-mr-1" />单个换工号</el-button>
        <el-button @click="wizardVisible = true" v-if="can('emp:batch-change-no')"><AppIcon name="Notebook" class="u-mr-1" />批量换工号</el-button>
      </div>
      <span class="muted">换号记录不可删除；工号逐个递增且永不复用</span>
    </div>

    <!-- 记录列表：全公司换号记录（单个 + 批量），服务端已带员工与操作人姓名 -->
    <el-table empty-text="暂无数据" :data="history" v-loading="loading" stripe>
      <el-table-column label="员工" min-width="170">
        <template #default="{ row }">{{ row.empName || row.empId }}<div class="muted mono">{{ row.newLongNo }}</div></template>
      </el-table-column>
      <el-table-column label="旧工号 → 新工号">
        <template #default="{ row }"><span class="mono">{{ pad(row.oldEmpNo) }} → <b>{{ pad(row.newEmpNo) }}</b></span></template>
      </el-table-column>
      <el-table-column label="旧短工号 → 新短工号">
        <template #default="{ row }"><span class="mono">{{ row.oldShortNo }} → <b>{{ row.newShortNo }}</b></span></template>
      </el-table-column>
      <el-table-column label="类型" width="80">
        <template #default="{ row }">
          <el-tag size="small" :type="row.batchNo ? 'info' : 'primary'">{{ row.batchNo ? '批量' : '单个' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="reason" label="原因" min-width="140" show-overflow-tooltip />
      <el-table-column label="操作人" width="120">
        <template #default="{ row }">{{ row.operatorName || row.operatorId || '—' }}</template>
      </el-table-column>
      <el-table-column prop="createdAt" label="时间" width="170" :formatter="dateTimeFormatter" />
      <el-table-column prop="batchNo" label="批次号" width="170" show-overflow-tooltip />
    </el-table>
    <el-pagination background layout="total, prev, pager, next"  class="u-justify-end u-mt-3"
                   :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />

    <!-- 单个换号 -->
    <el-dialog v-model="singleDialog" title="单个换工号" width="520" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="员工">
          <el-select v-model="single.empId" filterable remote :remote-method="searchEmp"  class="u-w-full" placeholder="输入姓名或工号搜索">
            <el-option v-for="e in empOptions" :key="e.empId" :label="`${e.name}（${e.longNo}）`" :value="e.empId" />
          </el-select>
        </el-form-item>
        <el-form-item label="新工号"><el-input v-model="single.newEmpNo" placeholder="留空自动取下一个可用号" /></el-form-item>
        <el-form-item label="换号原因" required><el-input v-model="single.reason" type="textarea" /></el-form-item>
      </el-form>
      <el-alert type="error" :closable="false" title="旧工号将立即失效且不可再登录；权限与历史记录保持不变；记录不可删除。" />
      <template #footer>
        <el-button @click="singleDialog = false">取消</el-button>
        <el-button type="danger" @click="doSingle">确认换号</el-button>
      </template>
    </el-dialog>

    <!-- 批量向导 -->
    <el-dialog v-model="wizardVisible" title="批量换工号" width="860" destroy-on-close @closed="resetWizard">
      <el-steps :active="step" align-center  class="u-mb-4">
        <el-step title="上传文件" /><el-step title="校验报告" /><el-step title="预览确认" /><el-step title="执行结果" />
      </el-steps>

      <div v-if="step === 0">
        <div  class="u-flex u-justify-between u-mb-10px">
          <b>上传批量换工号文件</b>
          <el-button @click="downloadTemplate"><AppIcon name="Download" class="u-mr-1" />下载 Excel 模板</el-button>
        </div>
        <el-upload drag :auto-upload="false" :limit="1" :on-change="onFileChange" accept=".xlsx,.xls">
          <el-icon  class="u-text-32px u-text-tertiary"><upload-filled /></el-icon>
          <div>点击或拖拽 Excel 文件到此处上传</div>
          <template #tip><div class="muted">模板列：旧工号（必填）｜新工号（留空自动取号）｜换号原因（必填）｜备注，单次最多 500 行</div></template>
        </el-upload>
        <div  class="u-text-right u-mt-12px">
          <el-button type="primary" :disabled="!file" :loading="validating" @click="doValidate">上传并校验</el-button>
        </div>
      </div>

      <div v-else-if="step === 1">
        <el-alert type="info" :closable="false"  class="u-mb-10px"
                  :title="`共 ${report.length} 行：通过 ${okCount}，失败 ${failCount}`" />
        <el-table empty-text="暂无数据" :data="report" size="small" max-height="360">
          <el-table-column prop="row" label="行号" width="70" />
          <el-table-column prop="oldEmpNo" label="旧工号" width="100" />
          <el-table-column prop="empName" label="员工" width="100" />
          <el-table-column prop="newEmpNo" label="拟新工号" width="100" />
          <el-table-column label="结果" width="90">
            <template #default="{ row }"><el-tag size="small" :type="row.ok ? 'success' : 'danger'">{{ row.ok ? '通过' : '失败' }}</el-tag></template>
          </el-table-column>
          <el-table-column label="说明">
            <template #default="{ row }"><span :style="row.ok ? '' : 'color:var(--mfp-color-danger)'">{{ row.ok ? (row.resolvedNewEmpNo === -1 ? '执行时自动取号' : '新短工号将重算') : (row.error || row.reason2) }}</span></template>
          </el-table-column>
        </el-table>
        <div  class="u-text-right u-mt-12px">
          <el-button @click="step = 0">上一步</el-button>
          <el-button type="primary" :disabled="okCount === 0" @click="step = 2">下一步（预览确认）</el-button>
        </div>
      </div>

      <div v-else-if="step === 2">
        <el-alert type="warning" :closable="false"  class="u-mb-10px"
                  :title="`即将对 ${okCount} 名员工执行换工号；执行后旧工号立即失效、不可恢复，请再次核对。`" />
        <el-table empty-text="暂无数据" :data="okRows" size="small" max-height="360">
          <el-table-column prop="row" label="行号" width="70" />
          <el-table-column prop="oldEmpNo" label="旧工号" width="100" />
          <el-table-column prop="empName" label="员工" width="100" />
          <el-table-column prop="newEmpNo" label="新工号" width="100" />
          <el-table-column prop="reason" label="原因" />
        </el-table>
        <div  class="u-text-right u-mt-12px">
          <el-button @click="step = 1">上一步</el-button>
          <el-button type="danger" :loading="executing" @click="doExecute">确认执行（{{ okCount }} 条）</el-button>
        </div>
      </div>

      <div v-else>
        <el-alert type="success" :closable="false"  class="u-mb-10px"
                  :title="`执行完成：成功 ${result?.success}，失败 ${result?.fail}　批次号 ${result?.batchNo}`" />
        <el-table empty-text="暂无数据" :data="result?.report || []" size="small" max-height="360">
          <el-table-column prop="empName" label="员工" width="100" />
          <el-table-column label="执行状态" width="100">
            <template #default="{ row }"><el-tag size="small" :type="row.ok ? 'success' : 'danger'">{{ row.ok ? '成功' : '失败' }}</el-tag></template>
          </el-table-column>
          <el-table-column label="说明">
            <template #default="{ row }">{{ row.ok ? '新短工号已生效，旧号已失效' : row.error }}</template>
          </el-table-column>
        </el-table>
        <div  class="u-text-right u-mt-12px">
          <el-button type="primary" @click="finishWizard">完成</el-button>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import AppIcon from '../../components/AppIcon.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { UploadFilled } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { batchValidateChangeNo, batchExecuteChangeNo, importTemplateUrl, empSearch, empChangeNo, changeNoRecords } from '../../api'
import { useAuthStore } from '../../stores/auth'
import { dateTimeFormatter } from '../../utils/format'
import { downloadWithToken } from '../../utils/download'

const authStore = useAuthStore()
const can = (code: string) => authStore.hasPerm(code)

const history = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ pageNum: 1, pageSize: 20 })
const singleDialog = ref(false)
const single = reactive({ empId: '', newEmpNo: '', reason: '' })
const empOptions = ref<any[]>([])

const wizardVisible = ref(false)
const step = ref(0)
const file = ref<File | null>(null)
const validating = ref(false)
const executing = ref(false)
const report = ref<any[]>([])
const batchNo = ref('')
const result = ref<any>(null)

const okRows = computed(() => report.value.filter(r => r.ok))
const okCount = computed(() => okRows.value.length)
const failCount = computed(() => report.value.filter(r => !r.ok).length)

const pad = (n: any) => String(n).padStart(8, '0')

const load = async () => {
  loading.value = true
  try {
    // 全公司换号记录（单个 + 批量），服务端分页并带员工/操作人姓名
    const d: any = await changeNoRecords(query)
    history.value = d.list
    total.value = d.total
  } finally {
    loading.value = false
  }
}

const openSingle = () => {
  Object.assign(single, { empId: '', newEmpNo: '', reason: '' })
  empOptions.value = []
  singleDialog.value = true
}
const searchEmp = async (kw: string) => {
  if (!kw) return
  empOptions.value = await empSearch(kw) as any
}
const doSingle = async () => {
  if (!single.empId) return ElMessage.warning('请选择员工')
  if (!single.reason?.trim()) return ElMessage.warning('换号原因必填')
  await empChangeNo(single.empId, { newEmpNo: single.newEmpNo ? Number(single.newEmpNo) : null, reason: single.reason })
  ElMessage.success('换号成功')
  singleDialog.value = false
  query.pageNum = 1
  load()
}

// 模板接口需要登录态，不能用 window.open（不带令牌会打开一个 10003 的 JSON 页面）
const downloadTemplate = () => downloadWithToken(importTemplateUrl('BATCH_CHANGE_NO'), '批量换工号模板.xlsx')
const onFileChange = (f: any) => { file.value = f.raw }
const doValidate = async () => {
  validating.value = true
  try {
    const fd = new FormData()
    fd.append('file', file.value!)
    const data: any = await batchValidateChangeNo(fd)
    report.value = data.report
    batchNo.value = data.batchNo
    step.value = 1
  } finally {
    validating.value = false
  }
}
const doExecute = async () => {
  executing.value = true
  try {
    result.value = await batchExecuteChangeNo(batchNo.value)
    step.value = 3
  } finally {
    executing.value = false
  }
}
const resetWizard = () => { step.value = 0; file.value = null; report.value = []; result.value = null; batchNo.value = '' }
const finishWizard = () => { wizardVisible.value = false; load() }

onMounted(load)
</script>
