<template>
  <div class="page-card" v-if="data">
    <div class="toolbar">
      <div>
        <b class="u-text-15px">{{ data.task?.nodeName }}</b>
        <span class="muted u-ml-2">{{ data.definition?.name }} v{{ data.definition?.version }} · 发起人
          <span>{{ names.of(data.instance?.initiatorId) }}</span></span>
      </div>
      <el-button size="small" @click="openInstancePage(data.instance?.id)">查看流程单</el-button>
    </div>

    <!-- 表单（服务端裁剪后的数据；部分字段对无权者已隐藏；formSchema 可能是 Map 或字符串） -->
    <div class="section-title">表单填写</div>
    <el-form label-width="110px" class="form-area">
      <FormRenderer
        ref="renderer"
        :schema="data.formSchema"
        :model-value="form"
        :mode="editable ? 'edit' : 'readonly'"
        @effective-required-change="keys => requiredCount = keys.length"
      />
    </el-form>
    <div v-if="editable && requiredCount" class="muted form-hint">共 {{ requiredCount }} 项必填，提交时由服务端统一复核。</div>

    <!-- 处理意见与按钮 -->
    <div class="section-title">处理意见</div>
    <el-input v-model="opinion" type="textarea" :rows="2" class="u-mw-640px" placeholder="处理意见（驳回/转审时建议填写）" />

    <div class="btn-bar">
      <template v-for="b in buttons" :key="b">
        <!-- 发起节点的 AGREE 是「提交申请」；问卷任务只保留「提交问卷」 -->
        <el-button v-if="b === 'AGREE' && !isSurvey" type="success" @click="doComplete('AGREE')">{{ isStartNode ? '提交申请' : '同意' }}</el-button>
        <el-button v-else-if="b === 'REJECT'" type="danger" plain @click="onReject">驳回</el-button>
        <el-button v-else-if="b === 'RETURN'" type="warning" plain @click="onReturn">退回</el-button>
        <el-button v-else-if="b === 'TRANSFER'" @click="onTransfer">转审</el-button>
        <el-button v-else-if="b === 'SAVE'" @click="doSave">保存</el-button>
      </template>
      <el-button v-if="isSurvey" type="primary" @click="doSurveySubmit">提交问卷</el-button>
    </div>
    <el-alert type="info" :closable="false" class="u-mt-10px u-mw-640px"
              title="按钮由接口返回快照决定（服务端校验按钮权限）；提交时服务端过滤无编辑权限的字段。" />

    <!-- 驳回目标 -->
    <el-dialog v-model="rejectDialog" title="驳回" width="440">
      <el-form label-width="90px">
        <el-form-item label="驳回目标">
          <el-select v-model="targetNodeId" class="u-w-full">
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

    <!-- 退回目标 -->
    <el-dialog v-model="returnDialog" title="退回" width="440">
      <el-form label-width="90px">
        <el-form-item label="退回目标">
          <el-select v-model="returnTargetNodeId" class="u-w-full">
            <el-option label="发起节点" value="start" />
            <el-option v-for="n in nodeOptions" :key="n.key" :label="n.name" :value="n.key" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="returnDialog = false">取消</el-button>
        <el-button type="warning" @click="doComplete('RETURN')">确认退回</el-button>
      </template>
    </el-dialog>

    <!-- 转审 -->
    <el-dialog v-model="transferDialog" title="转审" width="440">
      <el-form label-width="90px">
        <el-form-item label="转办人">
          <el-select v-model="transferTo" filterable remote :remote-method="searchEmp" class="u-w-full" placeholder="输入姓名或工号搜索">
            <el-option v-for="e in empOptions" :key="e.empId" :label="`${e.name}（${e.longNo}）`" :value="e.empId" />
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
    <el-timeline class="u-pl-6px">
      <el-timeline-item v-for="t in data.trace" :key="t.id"
                        :type="t.action === 'AGREE' ? 'success' : t.action === 'REJECT' ? 'danger' : t.action === 'RETURN' ? 'warning' : 'primary'">
        <div class="u-font-semibold">{{ nodeNameOf(t) }} · {{ actionText(t.action) }}<template v-if="t.targetId"> → {{ names.of(t.targetId) }}</template></div>
        <div class="muted">{{ t.operatorId ? names.of(t.operatorId) : '系统' }} · {{ fmtDateTime(t.createdAt) }}</div>
        <div v-if="t.opinion" class="u-text-13px u-mt-3px">{{ t.opinion }}</div>
      </el-timeline-item>
    </el-timeline>
  </div>

  <LoadingState v-else-if="loading" type="detail" />
  <ErrorState v-else-if="error" :error="error" @retry="load" />
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { taskDetail, taskComplete, taskSaveDraft, surveySubmit, empSearch } from '../../api'
import LoadingState from '../../components/LoadingState.vue'
import ErrorState from '../../components/ErrorState.vue'
import FormRenderer from '../../components/FormRenderer.vue'
import { useNamesStore } from '../../stores/names'
import { toAppError, type AppError } from '../../utils/error'
import { fmtDateTime, safeJsonParse } from '../../utils/format'
import { openInstancePage } from '../../utils/nav'

const route = useRoute()
const router = useRouter()
const names = useNamesStore()
const data = ref<any>(null)
const loading = ref(false)
const error = ref<AppError | null>(null)
const form = reactive<any>({})
const renderer = ref<InstanceType<typeof FormRenderer> | null>(null)
const requiredCount = ref(0)
const opinion = ref('')
const rejectDialog = ref(false)
const returnDialog = ref(false)
const transferDialog = ref(false)
const targetNodeId = ref('start')
const returnTargetNodeId = ref('start')
const transferTo = ref('')
const empOptions = ref<any[]>([])

const buttons = computed(() => safeJsonParse<any[]>(data.value?.task?.buttons || '[]', []))
const editable = computed(() => buttons.value.some(b => ['AGREE', 'SAVE'].includes(b)))
const isSurvey = computed(() => data.value?.instance?.bizType === 'SURVEY')
/** 当前任务落在发起节点：此时点确认是「提交申请」，不是审批的「同意」 */
const isStartNode = computed(() => data.value?.task?.nodeKey === 'start')
const nodeOptions = computed(() => {
  // 驳回/退回目标：从轨迹中提取已过的节点；发起节点已单独列出，避免下拉里出现两个等价选项
  const seen: any[] = []
  for (const t of data.value?.trace || []) {
    if (t.nodeKey && t.nodeKey !== 'start' && t.nodeKey !== data.value?.task?.nodeKey && !seen.find(s => s.key === t.nodeKey)) {
      seen.push({ key: t.nodeKey, name: t.nodeName || t.nodeKey })
    }
  }
  return seen
})
/** 节点名：催办等轨迹记录不带节点名，用同一节点其它记录里的名称，实在取不到才显示 key */
const nodeNameOf = (t: any) => {
  if (t.nodeName) return t.nodeName
  const named = (data.value?.trace || []).find((x: any) => x.nodeKey === t.nodeKey && x.nodeName)
  return named?.nodeName || t.nodeKey
}
const actionText = (a: string) => ({
  CREATE: '发起', AGREE: '同意', REJECT: '驳回', RETURN: '退回', TRANSFER: '转审', RECALL: '撤回',
  TERMINATE: '撤单', URGE: '催办', SAVE: '保存', CC: '抄送', SUBMIT: '提交'
} as any)[a] || a

const searchEmp = async (kw: string) => {
  if (!kw) return
  empOptions.value = await empSearch(kw) as any
}

const load = async () => {
  loading.value = true
  error.value = null
  try {
    data.value = await taskDetail(route.params.taskId as string)
    // formSchema 由后端以 Map 返回，交给 FormRenderer 归一化；此处不再用 safeJsonParse 吞掉对象
    Object.assign(form, data.value.formData || {})
    // 发起人 / 轨迹操作人 / 转审目标 都是平台人员 ID，批量换成姓名
    await names.ensure([
      data.value.instance?.initiatorId,
      ...(data.value.trace || []).flatMap((t: any) => [t.operatorId, t.targetId])
    ])
    await nextTick()
    renderer.value?.applyDefaults()
  } catch (e) {
    error.value = toAppError(e)
  } finally {
    loading.value = false
  }
}

const onReject = () => { targetNodeId.value = 'start'; rejectDialog.value = true }
const onReturn = () => { returnTargetNodeId.value = 'start'; returnDialog.value = true }
const onTransfer = () => {
  transferTo.value = ''
  empOptions.value = []
  transferDialog.value = true
}

const doComplete = async (action: string) => {
  if (action === 'TRANSFER' && !transferTo.value) return ElMessage.warning('请选择转办人')
  await taskComplete(route.params.taskId as string, {
    action, opinion: opinion.value,
    formData: editable.value ? form : undefined,
    targetNodeId: action === 'REJECT' ? targetNodeId.value
      : action === 'RETURN' ? returnTargetNodeId.value : undefined,
    transferTo: action === 'TRANSFER' ? transferTo.value : undefined
  })
  ElMessage.success('处理完成')
  rejectDialog.value = false
  returnDialog.value = false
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
.section-title { font-size: 13px; font-weight: 600; margin: 16px 0 10px; padding-left: 8px; border-left: 3px solid var(--mfp-color-primary); }
.form-area { max-width: 900px; }
.form-hint { font-size: var(--mfp-font-size-xs); margin-top: -4px; }
.btn-bar { margin-top: 14px; }
</style>
