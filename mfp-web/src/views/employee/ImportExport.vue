<template>
  <div class="page-card">
    <el-alert type="info" :closable="false" style="margin-bottom:14px"
              title="员工导入与批量换工号共用向导模式：模板下载 → 上传校验 → 预览确认 → 执行结果；导出执行字段级权限过滤。" />

    <el-tabs v-model="tab" @tab-change="loadTasks">
      <el-tab-pane label="员工批量导入" name="import">
        <div style="display:flex;justify-content:space-between;margin-bottom:10px">
          <b>上传员工导入文件</b>
          <el-button @click="downloadTemplate('IMPORT_EMP')">⬇️ 下载 Excel 模板</el-button>
        </div>
        <el-upload drag :auto-upload="false" :limit="1" :on-change="onFileChange" accept=".xlsx,.xls">
          <el-icon style="font-size:32px;color:#9CA3AF"><upload-filled /></el-icon>
          <div>模板列：姓名(必填)、出生年月、地址、手机号码、邮箱、部门(名称)、岗位(名称)、入职日期</div>
        </el-upload>
        <div style="text-align:right;margin-top:12px">
          <el-button type="primary" :disabled="!file" :loading="busy" @click="doValidate('IMPORT_EMP')">上传并校验</el-button>
        </div>
      </el-tab-pane>
      <el-tab-pane label="任务记录" name="tasks">
        <el-table :data="tasks" size="small" stripe>
          <el-table-column prop="batchNo" label="批次号" width="180" />
          <el-table-column label="类型" width="120">
            <template #default="{ row }">
              <el-tag size="small" :type="row.bizType === 'IMPORT_EMP' ? 'primary' : 'warning'">
                {{ row.bizType === 'IMPORT_EMP' ? '员工导入' : '批量换工号' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="total" label="总数" width="70" />
          <el-table-column prop="success" label="成功" width="70" />
          <el-table-column prop="fail" label="失败" width="70" />
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'EXECUTED' ? 'success' : row.status === 'FAILED' ? 'danger' : 'info'">{{ row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="operatorId" label="发起人" width="130" />
          <el-table-column prop="createdAt" label="时间" width="170" />
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 校验报告 / 预览 / 结果 -->
    <el-dialog v-model="reportDialog" title="校验报告" width="820">
      <el-alert type="info" :closable="false" style="margin-bottom:10px"
                :title="`共 ${report.length} 行：通过 ${okCount}，失败 ${failCount}`" />
      <el-table :data="report" size="small" max-height="380">
        <el-table-column prop="row" label="行号" width="70" />
        <el-table-column prop="name" label="姓名" width="100" />
        <el-table-column prop="phone" label="手机号" width="130" />
        <el-table-column label="结果" width="90">
          <template #default="{ row }"><el-tag size="small" :type="row.ok ? 'success' : 'danger'">{{ row.ok ? '通过' : '失败' }}</el-tag></template>
        </el-table-column>
        <el-table-column label="说明">
          <template #default="{ row }"><span :style="row.ok ? '' : 'color:#DC2626'">{{ row.ok ? '将生成新工号与初始账号' : row.error }}</span></template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button type="primary" :disabled="okCount === 0" :loading="busy" @click="doExecute('IMPORT_EMP')">下一步（预览确认 {{ okCount }} 条）</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="resultDialog" title="执行结果" width="720">
      <el-alert type="success" :closable="false" style="margin-bottom:10px"
                :title="`执行完成：成功 ${result?.success}，失败 ${result?.fail}　批次号 ${result?.batchNo}`" />
      <el-table :data="result?.report || []" size="small" max-height="380">
        <el-table-column prop="name" label="姓名" width="100" />
        <el-table-column label="执行状态" width="100">
          <template #default="{ row }"><el-tag size="small" :type="row.ok ? 'success' : 'danger'">{{ row.ok ? '成功' : '失败' }}</el-tag></template>
        </el-table-column>
        <el-table-column label="结果">
          <template #default="{ row }">
            <span v-if="row.ok" class="mono">工号 {{ row.result?.empNoDisplay }} · {{ row.result?.longNo }} · 初始密码 {{ row.result?.initPassword }}</span>
            <span v-else style="color:#DC2626">{{ row.error }}</span>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { UploadFilled } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { importValidate, importExecute, importTemplateUrl, importTasks } from '../../api'

const tab = ref('import')
const file = ref<File | null>(null)
const busy = ref(false)
const report = ref<any[]>([])
const reportDialog = ref(false)
const resultDialog = ref(false)
const result = ref<any>(null)
const batchNo = ref('')
const tasks = ref<any[]>([])

const okRows = computed(() => report.value.filter(r => r.ok))
const okCount = computed(() => okRows.value.length)
const failCount = computed(() => report.value.filter(r => !r.ok).length)

const downloadTemplate = (bizType: string) => window.open(importTemplateUrl(bizType))
const onFileChange = (f: any) => { file.value = f.raw }
const doValidate = async (bizType: string) => {
  busy.value = true
  try {
    const fd = new FormData()
    fd.append('file', file.value!)
    const data: any = bizType === 'IMPORT_EMP' ? await importValidate(fd) : await (await import('../../api')).batchValidateChangeNo(fd)
    report.value = data.report
    batchNo.value = data.batchNo
    reportDialog.value = true
  } finally {
    busy.value = false
  }
}
const doExecute = async (bizType: string) => {
  busy.value = true
  try {
    result.value = bizType === 'IMPORT_EMP' ? await importExecute(batchNo.value) : await (await import('../../api')).batchExecuteChangeNo(batchNo.value)
    reportDialog.value = false
    resultDialog.value = true
    loadTasks()
  } finally {
    busy.value = false
  }
}
const loadTasks = async () => { tasks.value = await importTasks() as any }
onMounted(loadTasks)
</script>
