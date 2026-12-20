<template>
  <el-dialog
    :model-value="modelValue"
    title="版本对比"
    width="1000px"
    top="5vh"
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-loading="loading" class="compare-body">
      <div class="compare-toolbar">
        <span class="compare-label">版本 A</span>
        <el-select v-model="versionA" size="small" class="compare-select" placeholder="请选择版本">
          <el-option v-for="o in options" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <AppIcon name="ArrowRight" class="compare-arrow" />
        <span class="compare-label">版本 B</span>
        <el-select v-model="versionB" size="small" class="compare-select" placeholder="请选择版本">
          <el-option v-for="o in options" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <div class="u-flex-1"></div>
        <el-tag v-if="summary.add" type="success" effect="plain">新增 {{ summary.add }}</el-tag>
        <el-tag v-if="summary.del" type="danger" effect="plain">删除 {{ summary.del }}</el-tag>
        <el-tag v-if="summary.mod" type="warning" effect="plain">修改 {{ summary.mod }}</el-tag>
        <el-tag v-if="!summary.add && !summary.del && !summary.mod" effect="plain">无差异</el-tag>
      </div>

      <el-alert
        v-if="versions.length < 2"
        class="compare-hint"
        type="info"
        :closable="false"
        title="暂无可对比的其他版本"
        description="当前流程仅有一个历史版本，可与右侧的「当前编辑版本」对比实时草稿。"
        show-icon
      />

      <div class="compare-columns">
        <div class="compare-col">
          <div class="compare-col-title">A · {{ optionLabel(versionA) }}</div>
          <div class="compare-col-meta">节点 {{ modelA.nodes.length }} · 连线 {{ modelA.flows.length }}</div>
        </div>
        <div class="compare-col">
          <div class="compare-col-title">B · {{ optionLabel(versionB) }}</div>
          <div class="compare-col-meta">节点 {{ modelB.nodes.length }} · 连线 {{ modelB.flows.length }}</div>
        </div>
      </div>

      <div class="compare-section-title">节点变化</div>
      <el-table :data="nodeRows" size="small" border max-height="240" :row-class-name="rowClass" empty-text="节点无变化">
        <el-table-column label="变化" width="80">
          <template #default="{ row }">
            <el-tag :type="tagType(row.kind)" effect="dark" size="small">{{ kindLabel(row.kind) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="节点" width="180" prop="target" show-overflow-tooltip />
        <el-table-column label="字段" width="110" prop="field" show-overflow-tooltip />
        <el-table-column label="旧值 A" prop="before" show-overflow-tooltip />
        <el-table-column label="新值 B" prop="after" show-overflow-tooltip />
      </el-table>

      <div class="compare-section-title">连线变化</div>
      <el-table :data="flowRows" size="small" border max-height="200" :row-class-name="rowClass" empty-text="连线无变化">
        <el-table-column label="变化" width="80">
          <template #default="{ row }">
            <el-tag :type="tagType(row.kind)" effect="dark" size="small">{{ kindLabel(row.kind) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="连线" width="240" prop="target" show-overflow-tooltip />
        <el-table-column label="字段" width="110" prop="field" show-overflow-tooltip />
        <el-table-column label="旧值 A" prop="before" show-overflow-tooltip />
        <el-table-column label="新值 B" prop="after" show-overflow-tooltip />
      </el-table>
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import AppIcon from '../../components/AppIcon.vue'
import { defVersions } from '../../api'
import { safeJsonParse } from '../../utils/format'

const props = defineProps<{
  modelValue: boolean
  definitionId: string | number
  currentContent: string
  currentVersion?: number
}>()
const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
}>()

interface CompareOption { value: string; label: string; content: string }
interface ContentModel { nodes: any[]; flows: any[] }
interface DiffRow {
  kind: 'add' | 'del' | 'mod'
  group: 'node' | 'flow'
  target: string
  field: string
  before: string
  after: string
}

const CURRENT = '__current__'
const loading = ref(false)
const versions = ref<any[]>([])
const versionA = ref('')
const versionB = ref(CURRENT)

/** 节点需要逐字段对比的属性（顺序即展示顺序） */
const NODE_FIELDS = [
  'name', 'type', 'assignee', 'buttons', 'formKey', 'fieldPerm', 'subFlow',
  'parentKey', 'level', 'message', 'todo', 'timeoutHours'
]
const NODE_FIELD_LABEL: Record<string, string> = {
  name: '名称', type: '类型', assignee: '处理人', buttons: '按钮', formKey: '表单',
  fieldPerm: '字段权限', subFlow: '子流程', parentKey: '父节点', level: '层级',
  message: '消息模板', todo: '生成待办', timeoutHours: '超时时限'
}

const options = computed<CompareOption[]>(() => [
  {
    value: CURRENT,
    label: `当前编辑版本（v${props.currentVersion ?? '-'}）`,
    content: props.currentContent || '{}'
  },
  ...versions.value.map((v: any) => ({
    value: String(v.id),
    label: `v${v.version ?? '-'} · ${{ PUBLISHED: '已发布', DRAFT: '草稿', OFFLINE: '已下线' }[v.status as string] || v.status || '未知'}`,
    content: String(v.content || '{}')
  }))
])

const optionLabel = (value: string): string =>
  options.value.find(o => o.value === value)?.label || '未选择'

const parseContent = (content: string): ContentModel => {
  const model = safeJsonParse<any>(content || '{}', {})
  return {
    nodes: Array.isArray(model.nodes) ? model.nodes : [],
    flows: Array.isArray(model.flows) ? model.flows : []
  }
}
const modelA = computed<ContentModel>(() => parseContent(options.value.find(o => o.value === versionA.value)?.content || '{}'))
const modelB = computed<ContentModel>(() => parseContent(options.value.find(o => o.value === versionB.value)?.content || '{}'))

const displayValue = (value: unknown): string => {
  if (value === undefined || value === null || value === '') return '（空）'
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}
const equalsValue = (a: unknown, b: unknown): boolean => {
  if (a === b) return true
  if (a && b && typeof a === 'object' && typeof b === 'object') {
    return JSON.stringify(a) === JSON.stringify(b)
  }
  return displayValue(a) === displayValue(b)
}
const nodeTitle = (n: any): string => `${n?.name || n?.key || '未知节点'}（${n?.key || '-'}）`
const flowTitle = (f: any): string => `${f?.from || '?'} → ${f?.to || '?'}`

const rows = computed<DiffRow[]>(() => {
  const result: DiffRow[] = []
  const aNodes = new Map<string, any>(modelA.value.nodes.map((n: any) => [String(n?.key), n]))
  const bNodes = new Map<string, any>(modelB.value.nodes.map((n: any) => [String(n?.key), n]))

  for (const [key, node] of aNodes) {
    const other = bNodes.get(key)
    if (!other) {
      result.push({ kind: 'del', group: 'node', target: nodeTitle(node), field: '整个节点', before: displayValue(node), after: '（空）' })
      continue
    }
    for (const field of NODE_FIELDS) {
      if (!equalsValue(node[field], other[field])) {
        result.push({
          kind: 'mod', group: 'node', target: nodeTitle(other),
          field: NODE_FIELD_LABEL[field] || field,
          before: displayValue(node[field]), after: displayValue(other[field])
        })
      }
    }
  }
  for (const [key, node] of bNodes) {
    if (!aNodes.has(key)) {
      result.push({ kind: 'add', group: 'node', target: nodeTitle(node), field: '整个节点', before: '（空）', after: displayValue(node) })
    }
  }

  const keyOf = (f: any) => `${f?.from}->${f?.to}`
  const aFlows = new Map<string, any>(modelA.value.flows.map(f => [keyOf(f), f]))
  const bFlows = new Map<string, any>(modelB.value.flows.map(f => [keyOf(f), f]))
  for (const [key, flow] of aFlows) {
    const other = bFlows.get(key)
    if (!other) {
      result.push({ kind: 'del', group: 'flow', target: flowTitle(flow), field: '整条连线', before: displayValue(flow.condition), after: '（空）' })
    } else if (!equalsValue(flow.condition, other.condition)) {
      result.push({ kind: 'mod', group: 'flow', target: flowTitle(flow), field: '条件', before: displayValue(flow.condition), after: displayValue(other.condition) })
    }
  }
  for (const [key, flow] of bFlows) {
    if (!aFlows.has(key)) {
      result.push({ kind: 'add', group: 'flow', target: flowTitle(flow), field: '整条连线', before: '（空）', after: displayValue(flow.condition) })
    }
  }
  return result
})

const nodeRows = computed(() => rows.value.filter(r => r.group === 'node'))
const flowRows = computed(() => rows.value.filter(r => r.group === 'flow'))
const summary = computed(() => ({
  add: rows.value.filter(r => r.kind === 'add').length,
  del: rows.value.filter(r => r.kind === 'del').length,
  mod: rows.value.filter(r => r.kind === 'mod').length
}))

const tagType = (kind: DiffRow['kind']) => ({ add: 'success', del: 'danger', mod: 'warning' } as any)[kind]
const kindLabel = (kind: DiffRow['kind']) => ({ add: '新增', del: '删除', mod: '修改' } as any)[kind]
const rowClass = ({ row }: { row: DiffRow }) => `diff-${row.kind}`

const loadVersions = async () => {
  loading.value = true
  try {
    const list: any = await defVersions(props.definitionId)
    versions.value = Array.isArray(list) ? list : []
    const published = versions.value.find((v: any) => v.status === 'PUBLISHED')
    const fallback = versions.value.find((v: any) => String(v.id) !== String(props.definitionId))
    versionA.value = published ? String(published.id) : (fallback ? String(fallback.id) : (versions.value[0] ? String(versions.value[0].id) : CURRENT))
    versionB.value = CURRENT
  } catch {
    versions.value = []
    ElMessage.warning('版本列表加载失败，可对比当前编辑内容')
  } finally {
    loading.value = false
  }
}

watch(() => props.modelValue, (visible: boolean) => {
  if (visible) void loadVersions()
})
</script>

<style scoped>
.compare-body { min-height: 260px; }
.compare-toolbar { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 12px; }
.compare-label { font-size: 12px; color: var(--mfp-color-text-secondary); }
.compare-select { width: 220px; }
.compare-arrow { color: var(--mfp-color-text-tertiary); }
.compare-hint { margin-bottom: 12px; }
.compare-columns { display: flex; gap: 12px; margin-bottom: 14px; }
.compare-col { flex: 1; padding: 10px 12px; background: var(--mfp-color-bg-muted); border: 1px solid var(--mfp-color-border); border-radius: var(--mfp-radius-md); }
.compare-col-title { font-size: 13px; font-weight: var(--mfp-font-weight-semibold); color: var(--mfp-color-text-primary); }
.compare-col-meta { font-size: 11px; color: var(--mfp-color-text-tertiary); margin-top: 4px; }
.compare-section-title { font-size: 13px; font-weight: var(--mfp-font-weight-semibold); color: var(--mfp-color-text-primary); margin: 12px 0 6px; }
.compare-body :deep(.diff-add td.el-table__cell) { color: var(--mfp-color-success); }
.compare-body :deep(.diff-del td.el-table__cell) { color: var(--mfp-color-danger); }
.compare-body :deep(.diff-mod td.el-table__cell) { color: var(--mfp-color-warning); }
</style>
