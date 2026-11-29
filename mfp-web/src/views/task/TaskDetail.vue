<template>
  <div class="page-card" v-if="data">
    <div class="toolbar">
      <div>
        <b style="font-size:15px">{{ data.task?.nodeName }}</b>
        <span class="muted" style="margin-left:8px">{{ data.definition?.name }} v{{ data.definition?.version }} · 发起人
          <span class="mono">{{ data.instance?.initiatorId }}</span></span>
      </div>
      <el-button size="small" @click="$router.push(`/todo/instance/${data.instance?.id}`)">查看流程单</el-button>
    </div>

    <!-- 表单（服务端裁剪后的数据；部分字段对无权者已隐藏） -->
    <div class="section-title">表单填写</div>
    <el-form label-width="110px" style="max-width:640px">
      <template v-for="f in schemaFields" :key="f.key">
        <el-form-item :label="f.label" :required="f.required">
          <el-input-number v-if="f.type === 'AMOUNT'" v-model="form[f.key]" :min="f.min" style="width:220px" :disabled="!editable" />
          <el-input v-else-if="f.type === 'TEXT'" v-model="form[f.key]" :disabled="!editable" />
          <el-input v-else-if="f.type === 'TEXTAREA'" v-model="form[f.key]" type="textarea" :rows="3" :disabled="!editable" />
          <el-date-picker v-else-if="f.type === 'DATE'" v-model="form[f.key]" value-format="YYYY-MM-DD" style="width:100%" :disabled="!editable" />
          <el-select v-else-if="f.type === 'SELECT'" v-model="form[f.key]" style="width:100%" :disabled="!editable">
            <el-option v-for="o in f.options || []" :key="o" :label="o" :value="o" />
          </el-select>
          <span v-else class="muted">{{ form[f.key] ?? '—' }}</span>
        </el-form-item>
      </template>
      <el-form-item v-if="!schemaFields.length" label="表单"><span class="muted">本节点无需填写表单</span></el-form-item>
    </el-form>

    <!-- 处理意见与按钮 -->
    <div class="section-title">处理意见</div>
    <el-input v-model="opinion" type="textarea" :rows="2" style="max-width:640px" placeholder="处理意见（驳回/转审时建议填写）" />

    <div class="btn-bar">
      <template v-for="b in buttons" :key="b">
        <el-button v-if="b === 'AGREE'" type="success" @click="doComplete('AGREE')">同意</el-button>
        <el-button v-else-if="b === 'REJECT'" type="danger" plain @click="onReject">驳回</el-button>
        <el-button v-else-if="b === 'TRANSFER'" @click="onTransfer">转审</el-button>
        <el-button v-else-if="b === 'SAVE'" @click="doSave">保存</el-button>
      </template>
      <el-button v-if="isSurvey" type="primary" @click="doSurveySubmit">提交问卷</el-button>
    </div>
    <el-alert type="info" :closable="false" style="margin-top:10px;max-width:640px"
              title="按钮由接口返回快照决定（服务端校验按钮权限）；提交时服务端过滤无编辑权限的字段。" />

    <!-- 驳回目标 -->
    <el-dialog v-model="rejectDialog" title="驳回" width="440">
      <el-form label-width="90px">
        <el-form-item label="退回目标">
          <el-select v-model="targetNodeId" style="width:100%">
            <el-option label="发起节点" value="start" />
            <el-option v-for="n in nodeOptions" :key="n.key" :label="n.name" :value="n.key" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rejectDialog = false">取消</el-button>
        <el-button type="danger" @click="doComplete('REJECT')">确认驳回</el-button>
      </template>
    </el-dialog>

    <!-- 转审 -->
    <el-dialog v-model="transferDialog" title="转审" width="440">
      <el-form label-width="90px">
        <el-form-item label="转办人">
          <el-select v-model="transferTo" filterable remote :remote-method="searchEmp" style="width:100%" placeholder="输入姓名或工号搜索">
            <el-option v-for="e in empOptions" :key="e.id" :label="`${e.name}（${e.longNo}）`" :value="e.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="transferDialog = false">取消</el-button>
        <el-button type="primary" @click="doComplete('TRANSFER')">确认转审</el-button>
      </template>
    </el-dialog>

    <!-- 轨迹 -->
    <div class="section-title">审批轨迹</div>
    <el-timeline style="padding-left:6px">
      <el-timeline-item v-for="t in data.trace" :key="t.id"
                        :type="t.action === 'AGREE' ? 'success' : t.action === 'REJECT' ? 'danger' : 'primary'">
        <div style="font-weight:600">{{ t.nodeName || t.nodeKey }} · {{ actionText(t.action) }}</div>
        <div class="muted">{{ t.operatorId }} · {{ t.createdAt }}</div>
        <div v-if="t.opinion" style="font-size:13px;margin-top:3px">{{ t.opinion }}</div>
      </el-timeline-item>
    </el-timeline>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { taskDetail, taskComplete, taskSaveDraft, surveySubmit, empSearch } from '../../api'

const route = useRoute()
const router = useRouter()
const data = ref<any>(null)
const form = reactive<any>({})
const opinion = ref('')
const rejectDialog = ref(false)
const transferDialog = ref(false)
const targetNodeId = ref('start')
const transferTo = ref('')
const empOptions = ref<any[]>([])

const schemaFields = computed(() => {
  try { return JSON.parse(data.value?.formSchema || '{}').fields || [] } catch { return [] }
})
const buttons = computed(() => {
  try { return JSON.parse(data.value?.task?.buttons || '[]') } catch { return [] }
})
const editable = computed(() => buttons.value.some(b => ['AGREE', 'SAVE'].includes(b)))
const isSurvey = computed(() => data.value?.instance?.bizType === 'SURVEY')
const nodeOptions = computed(() => {
  // 驳回目标：从轨迹中提取已过的审批节点
  const seen: any[] = []
  for (const t of data.value?.trace || []) {
    if (t.nodeKey && t.nodeKey !== data.value?.task?.nodeKey && !seen.find(s => s.key === t.nodeKey)) {
      seen.push({ key: t.nodeKey, name: t.nodeName || t.nodeKey })
    }
  }
  return seen
})
const actionText = (a: string) => ({
  CREATE: '发起', AGREE: '同意', REJECT: '驳回', TRANSFER: '转审', RECALL: '撤回',
  TERMINATE: '撤单', URGE: '催办', SAVE: '保存', CC: '抄送', SUBMIT: '提交'
} as any)[a] || a

const searchEmp = async (kw: string) => {
  if (!kw) return
  empOptions.value = await empSearch(kw) as any
}

const load = async () => {
  data.value = await taskDetail(route.params.taskId as string)
  Object.assign(form, data.value.formData || {})
}

const onReject = () => { targetNodeId.value = 'start'; rejectDialog.value = true }
const onTransfer = () => { transferDialog.value = true }

const doComplete = async (action: string) => {
  await taskComplete(route.params.taskId as string, {
    action, opinion: opinion.value,
    formData: editable.value ? form : undefined,
    targetNodeId: action === 'REJECT' ? targetNodeId.value : undefined,
    transferTo: action === 'TRANSFER' ? transferTo.value : undefined
  })
  ElMessage.success('处理完成')
  rejectDialog.value = false
  transferDialog.value = false
  router.push('/todo')
}
const doSave = async () => {
  await taskSaveDraft(route.params.taskId as string, form)
  ElMessage.success('草稿已保存')
}
const doSurveySubmit = async () => {
  await surveySubmit(route.params.taskId as string, form)
  ElMessage.success('问卷已提交，感谢填写')
  router.push('/todo')
}

onMounted(load)
</script>

<style scoped>
.section-title { font-size: 13px; font-weight: 600; margin: 16px 0 10px; padding-left: 8px; border-left: 3px solid #2563EB; }
.btn-bar { margin-top: 14px; }
</style>
