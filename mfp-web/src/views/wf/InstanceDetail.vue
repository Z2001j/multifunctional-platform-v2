<template>
  <div class="detail-page" v-if="data">
    <!-- 顶部工具条 -->
    <div class="toolbar">
      <div class="detail-head">
        <b class="u-text-15px">{{ data.instance?.title }}</b>
        <el-tag size="small" :type="statusTagType" class="u-ml-2">{{ statusText }}</el-tag>
      </div>
      <div class="detail-ops">
        <el-button size="small" v-if="data.instance?.status === 'RUNNING'" @click="doUrge">催办</el-button>
        <el-button size="small" v-if="data.instance?.status === 'RUNNING'" @click="doRecall">撤回</el-button>
        <el-button size="small" type="danger" plain v-if="data.instance?.status === 'RUNNING'" @click="doTerminate">撤单</el-button>
      </div>
    </div>

    <!-- ① 流程基础信息 -->
    <section class="info-section">
      <div class="info-title">流程基础信息</div>
      <div class="info-grid">
        <div class="info-item">
          <span class="info-label">需求单号</span>
          <span class="info-value mono">{{ data.instance?.id || '—' }}</span>
        </div>
        <div class="info-item">
          <span class="info-label">申请人</span>
          <span class="info-value">{{ data.applicantName || data.instance?.initiatorId || '—' }}</span>
        </div>
        <div class="info-item">
          <span class="info-label">流程状态</span>
          <span class="info-value">
            <el-tag size="small" :type="statusTagType">{{ statusText }}</el-tag>
          </span>
        </div>
        <div class="info-item">
          <span class="info-label">当前节点</span>
          <span class="info-value">{{ currentNodeName || '—' }}</span>
        </div>
        <div class="info-item">
          <span class="info-label">当前处理人</span>
          <span class="info-value">{{ data.currentHandler || '—' }}</span>
        </div>
      </div>
    </section>

    <!-- ② 节点表单内容（全量已填数据 + 该节点审核意见） -->
    <section class="info-section" v-if="!recordMode">
      <div class="info-title">
        <span>{{ sectionNodeName }}</span>
        <span class="info-sub muted u-text-xs" v-if="selectedNode">· {{ statusLabel(selectedNode.status) }}</span>
      </div>

      <!-- 该节点审核意见 -->
      <div class="opinion-block" v-if="nodeOpinions.length">
        <div class="opinion-label">审核意见</div>
        <div v-for="(op, i) in nodeOpinions" :key="i" class="opinion-item">
          <div class="opinion-meta">
            <span class="opinion-actor">{{ op.operator || '—' }}</span>
            <el-tag size="small" :type="op.tagType" class="u-ml-1">{{ op.tagText }}</el-tag>
            <span class="muted u-text-xs u-ml-2">{{ op.time || '—' }}</span>
          </div>
          <div class="opinion-text">{{ op.opinion || '（未填写意见）' }}</div>
        </div>
      </div>

      <el-form label-width="110px" class="form-area">
        <FormRenderer
          :schema="data.formSchema"
          :model-value="displayForm"
          mode="readonly"
          empty-text="暂无表单数据或无权查看任何字段"
        />
      </el-form>
    </section>

    <!-- ③ 相关流程附件 -->
    <section class="info-section">
      <div class="info-title">相关流程附件</div>
      <el-table :data="attachmentRows" size="small" border :empty-text="'暂无流程附件'">
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="fileName" label="文件名" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="att-name" :title="row.fileName">{{ row.fileName || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="fileType" label="文件类型" width="110" />
        <el-table-column label="关联节点" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ row.nodeName || row.nodeKey || '—' }}</span>
            <span v-if="row.fieldLabel" class="muted"> · {{ row.fieldLabel }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="uploaderId" label="上传人" width="110" />
        <el-table-column label="上传时间" width="150">
          <template #default="{ row }">{{ fmtDateTime(row.uploadedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="80" align="center">
          <template #default="{ row }">
            <el-button text size="small" type="primary" @click="downloadFile(row)">下载</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <!-- ④ 节点记录（仅当前节点 / 流程记录模式显示全部节点） -->
    <section class="info-section">
      <div class="info-title">{{ recordMode ? '流程记录' : `节点记录 · ${sectionNodeName}` }}</div>
      <el-table :data="recordRows" size="small" border :empty-text="'暂无节点记录'">
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="nodeName" label="节点名称" min-width="130" show-overflow-tooltip />
        <el-table-column prop="nodeStatus" label="节点状态" width="96" />
        <el-table-column prop="operator" label="处理人" width="110" />
        <el-table-column prop="opinion" label="处理意见" min-width="180" show-overflow-tooltip />
        <el-table-column label="处理时间" width="150">
          <template #default="{ row }">{{ row.handleTime || '—' }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="150">
          <template #default="{ row }">{{ row.createTime || '—' }}</template>
        </el-table-column>
      </el-table>
    </section>
  </div>

  <LoadingState v-else-if="loading" type="detail" />
  <ErrorState v-else-if="error" :error="error" @retry="load" />
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { instanceDetail, instanceUrge, instanceRecall, instanceTerminate } from '../../api'
import LoadingState from '../../components/LoadingState.vue'
import ErrorState from '../../components/ErrorState.vue'
import FormRenderer from '../../components/FormRenderer.vue'
import { toAppError, type AppError } from '../../utils/error'
import { coerceCheckbox, normalizeSchema } from '../../utils/formSchema'
import { fmtDateTime } from '../../utils/format'

const props = withDefaults(defineProps<{
  standalone?: boolean
  /** 当前选中的节点 key（由左侧导航传入） */
  selectedNodeKey?: string | null
  /** 流程记录模式：显示全部节点记录 */
  recordMode?: boolean
}>(), { standalone: false, selectedNodeKey: null, recordMode: false })

const emit = defineEmits<{ (e: 'loaded', data: any): void }>()

const route = useRoute()
const data = ref<any>(null)
const loading = ref(false)
const error = ref<AppError | null>(null)
/** 只读渲染用模型：CHECKBOX 旧值在此归一化为数组（不回写后端） */
const displayForm = reactive<Record<string, any>>({})

const STATUS_TEXT: Record<string, string> = { RUNNING: '运行中', COMPLETED: '已办结', TERMINATED: '已撤单' }
const statusText = computed(() => STATUS_TEXT[data.value?.instance?.status] || data.value?.instance?.status || '—')
const statusTagType = computed(() => {
  const s = data.value?.instance?.status
  return s === 'RUNNING' ? 'primary' : s === 'TERMINATED' ? 'danger' : 'success'
})

const statusLabel = (s: string) => ({
  CURRENT: '进行中', RUNNING: '进行中', PENDING: '进行中', PROCESSING: '进行中',
  DONE: '已完成', COMPLETED: '已完成',
  AGREED: '同意', TRANSFERRED: '转审', VOIDED: '作废', RECALLED: '撤回',
  WAIT: '未开始', TERMINATED: '已停止', REJECTED: '已驳回', SUSPENDED: '已挂起'
} as any)[s] || s || '—'

const actionText = (a: string) => ({
  CREATE: '发起', AGREE: '同意', REJECT: '驳回', RETURN: '退回', TRANSFER: '转审', RECALL: '撤回',
  TERMINATE: '撤单', URGE: '催办', SAVE: '保存', CC: '抄送', SUBMIT: '提交', SERVICE: '自动'
} as any)[a] || a

/** 扁平化节点树，便于按 key 查节点名 */
const flatNodes = computed<any[]>(() => {
  const out: any[] = []
  const walk = (arr: any[]) => arr.forEach(n => { out.push(n); if (n.children?.length) walk(n.children) })
  if (Array.isArray(data.value?.nodeTree)) walk(data.value.nodeTree)
  return out
})
const nodeByKey = computed(() => {
  const map = new Map<string, any>()
  flatNodes.value.forEach(n => map.set(n.key, n))
  return map
})

/** 当前选中的节点：优先外部传入，否则回退当前运行节点 */
const selectedNode = computed<any>(() => {
  const key = props.selectedNodeKey
  if (key && nodeByKey.value.has(key)) return nodeByKey.value.get(key)
  const cur = data.value?.instance?.currentNode
  return cur ? nodeByKey.value.get(cur) || null : null
})
const currentNodeName = computed(() => {
  const cur = data.value?.instance?.currentNode
  if (!cur) return ''
  return nodeByKey.value.get(cur)?.name || cur
})
const sectionNodeName = computed(() => selectedNode.value?.name || currentNodeName.value || '节点详情')

/** 该节点审核意见：从 nodeRecords[key] 中提取带 opinion 的记录（最新在上） */
const nodeOpinions = computed(() => {
  const key = selectedNode.value?.key
  const records: any[] = (key && data.value?.nodeRecords?.[key]) || []
  return records
    .filter(r => r.opinion && String(r.opinion).trim())
    .map(r => ({
      operator: r.operatorId || r.assigneeId || '—',
      tagText: r.type === 'LOG' ? actionText(r.action) : statusLabel(r.status),
      tagType: r.type === 'LOG' && r.action === 'REJECT' ? 'danger'
        : (r.type === 'LOG' && r.action === 'AGREE') || r.status === 'DONE' ? 'success' : 'info',
      time: fmtDateTime(r.finishedAt || r.createdAt),
      opinion: r.opinion
    }))
})

/** 附件列表（后端已按时间倒序） */
const attachmentRows = computed(() => {
  const list: any[] = data.value?.attachments || []
  return list.map(a => ({ ...a, fileType: a.fileType || '—' }))
})

/** 节点记录行：recordMode 显示全部节点（按最新时间倒序），否则仅当前节点 */
const recordRows = computed(() => {
  const all: any[] = data.value?.nodeRecords ? Object.entries(data.value.nodeRecords).flatMap(
    ([key, list]: any) => (list as any[]).map(r => ({ ...r, nodeKey: r.nodeKey || key }))
  ) : []
  const picked = props.recordMode
    ? all
    : all.filter(r => selectedNode.value && r.nodeKey === selectedNode.value.key)

  return picked
    .slice()
    .sort((a, b) => timeOf(b) - timeOf(a))
    .map(r => {
      const node = nodeByKey.value.get(r.nodeKey)
      const nodeName = r.nodeName || node?.name || r.nodeKey || '—'
      const isLog = r.type === 'LOG'
      return {
        nodeName,
        nodeStatus: isLog ? actionText(r.action) : statusLabel(r.status),
        operator: r.operatorId || r.assigneeId || '—',
        opinion: r.opinion || '—',
        handleTime: r.finishedAt ? fmtDateTime(r.finishedAt) : (isLog ? fmtDateTime(r.createdAt) : '—'),
        createTime: fmtDateTime(r.createdAt)
      }
    })
})

function timeOf(r: any): number {
  const t = r.finishedAt || r.createdAt
  const ms = t ? new Date(t).getTime() : 0
  return Number.isFinite(ms) ? ms : 0
}

const load = async () => {
  loading.value = true
  error.value = null
  try {
    data.value = await instanceDetail(route.params.instanceId as string)
    Object.keys(displayForm).forEach(key => delete displayForm[key])
    const raw = data.value.formData || {}
    const typeMap = new Map(normalizeSchema(data.value.formSchema).fields.map(f => [f.key, f.type] as const))
    for (const [key, value] of Object.entries(raw)) {
      displayForm[key] = typeMap.get(key) === 'CHECKBOX'
        ? coerceCheckbox(value)
        : (Array.isArray(value) ? [...value] : value)
    }
    emit('loaded', data.value)
  } catch (e) {
    error.value = toAppError(e)
  } finally {
    loading.value = false
  }
}

const doUrge = async () => {
  const n: any = await instanceUrge(route.params.instanceId as string)
  ElMessage.success(`已催办 ${n} 人`)
  load()
}
const doRecall = async () => {
  await ElMessageBox.confirm('撤回后流程退回上一节点重新处理。确认撤回？', '撤回', { type: 'warning' })
  try {
    await instanceRecall(route.params.instanceId as string)
    ElMessage.success('已撤回')
    load()
  } catch { /* 已被处理时后端拒绝 */ }
}
const doTerminate = async () => {
  const { value } = await ElMessageBox.prompt('请输入撤单原因', '撤单', { inputPattern: /\S+/, inputErrorMessage: '原因必填' })
  await instanceTerminate(route.params.instanceId as string, value)
  ElMessage.success('已撤单')
  load()
}

function downloadFile(row: any): void {
  const token = localStorage.getItem('mfp_token') || ''
  const url = `/api/web/wf/files/${row.fileId}/download`
  fetch(url, { headers: token ? { Authorization: token } : {} })
    .then(resp => {
      if (!resp.ok) throw new Error('下载失败')
      return resp.blob()
    })
    .then(blob => {
      const objUrl = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = objUrl
      a.download = row.fileName || `file-${row.fileId}`
      document.body.appendChild(a)
      a.click()
      a.remove()
      URL.revokeObjectURL(objUrl)
    })
    .catch(() => ElMessage.error('文件下载失败'))
}

watch(() => route.params.instanceId, () => { void load() })
onMounted(load)
</script>

<style scoped>
.detail-page { display: flex; flex-direction: column; gap: var(--mfp-space-4); }

.toolbar { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: var(--mfp-space-2); }
.detail-head { display: flex; align-items: center; min-width: 0; }
.detail-ops { display: flex; align-items: center; gap: var(--mfp-space-2); }

.info-section {
  background: var(--mfp-color-bg-card);
  border: 1px solid var(--mfp-color-border);
  border-radius: var(--mfp-radius-lg);
  padding: var(--mfp-space-4);
}
.info-title {
  display: flex;
  align-items: baseline;
  gap: var(--mfp-space-2);
  font-size: var(--mfp-font-size-md);
  font-weight: var(--mfp-font-weight-semibold);
  color: var(--mfp-color-text-primary);
  margin-bottom: var(--mfp-space-3);
  padding-left: var(--mfp-space-2);
  border-left: 3px solid var(--mfp-color-primary);
}
.info-sub { font-weight: var(--mfp-font-weight-normal); }

.info-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--mfp-space-3) var(--mfp-space-5);
}
.info-item { display: flex; align-items: center; gap: var(--mfp-space-2); min-width: 0; }
.info-label { flex-shrink: 0; width: 78px; color: var(--mfp-color-text-secondary); font-size: var(--mfp-font-size-sm); }
.info-value { flex: 1; min-width: 0; color: var(--mfp-color-text-primary); font-size: var(--mfp-font-size-base); word-break: break-all; }

/* 审核意见块 */
.opinion-block {
  margin-bottom: var(--mfp-space-3);
  padding: var(--mfp-space-3);
  background: var(--mfp-color-bg-muted);
  border: 1px solid var(--mfp-color-border-light);
  border-radius: var(--mfp-radius-md);
}
.opinion-label { font-size: var(--mfp-font-size-sm); font-weight: var(--mfp-font-weight-semibold); color: var(--mfp-color-text-secondary); margin-bottom: var(--mfp-space-2); }
.opinion-item { padding: var(--mfp-space-2) 0; border-top: 1px dashed var(--mfp-color-border); }
.opinion-item:first-of-type { border-top: none; padding-top: 0; }
.opinion-meta { display: flex; align-items: center; flex-wrap: wrap; gap: var(--mfp-space-1); margin-bottom: var(--mfp-space-1); }
.opinion-actor { font-size: var(--mfp-font-size-sm); font-weight: var(--mfp-font-weight-medium); color: var(--mfp-color-text-primary); }
.opinion-text { font-size: var(--mfp-font-size-base); color: var(--mfp-color-text-primary); white-space: pre-wrap; word-break: break-word; }

.form-area { max-width: 1000px; }
.att-name { color: var(--mfp-color-primary); }

@media (max-width: 1100px) {
  .info-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
