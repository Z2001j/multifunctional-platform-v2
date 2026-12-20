<template>
  <el-dialog
    :model-value="modelValue"
    title="流程模拟运行"
    width="700px"
    top="8vh"
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="sim-body">
      <div class="sim-tip">纯前端推演，不会创建实例、不写入数据库。开始节点为 {{ startName }}。</div>

      <div class="sim-columns">
        <div class="sim-panel">
          <div class="sim-panel-title">当前路径<span class="sim-count">{{ cursor + 1 }} / {{ steps.length }} 步</span></div>
          <div v-if="!steps.length" class="sim-empty">未找到开始节点，无法推演。请先在画布中标记 START 节点。</div>
          <div v-else class="sim-path">
            <div
              v-for="(step, i) in steps"
              :key="i"
              class="sim-step"
              :class="{ 'is-active': i === cursor, 'is-done': i < cursor, 'is-future': i > cursor }"
              @click="jumpTo(i)"
            >
              <span class="sim-step-mark">{{ i < cursor ? '✓' : i + 1 }}</span>
              <span class="sim-step-name">{{ nodeName(step.key) }}</span>
              <span v-if="step.parallel" class="sim-step-tag">并行</span>
              <span v-if="step.viaLabel" class="sim-step-via">{{ step.viaLabel }}</span>
            </div>
          </div>
        </div>

        <div class="sim-panel">
          <div class="sim-panel-title">可选分支</div>
          <div v-if="!currentNode" class="sim-empty">请先重置并开始推演。</div>
          <template v-else>
            <div class="sim-node-info">
              <div class="sim-node-name">{{ currentNode.name || currentNode.key }}</div>
              <div class="sim-node-type">{{ typeLabel(currentNode.type) }} · {{ currentNode.key }}</div>
            </div>
            <div v-if="isEnd" class="sim-empty">流程已到达结束节点或没有后继连线，推演结束。可重置重新推演。</div>
            <template v-else>
              <div class="sim-branch-hint">
                {{ isParallel ? '并行网关：将同时标记所有分支。' : (isChoice ? '排他网关：请选择一条分支继续。' : '下一步将沿以下连线继续：') }}
              </div>
              <button
                v-for="edge in outgoing"
                :key="edge.id"
                type="button"
                class="sim-branch"
                :class="{ 'sim-branch-picked': cursor < steps.length - 1 && edge.id === steps[cursor + 1]?.viaEdgeId }"
                @click="advance(edge)"
              >
                <AppIcon name="ArrowRight" />
                <span>{{ branchLabel(edge) }}</span>
              </button>
            </template>
          </template>
        </div>
      </div>

      <div v-if="limitHit" class="sim-warning">检测到可能的环路：已达到 {{ MAX_STEPS }} 步上限，推演已停止。</div>
    </div>

    <template #footer>
      <span class="sim-footer-note">画布高亮随推演实时同步，关闭后自动清除</span>
      <el-button :disabled="cursor === 0" @click="prev">上一步</el-button>
      <el-button type="primary" :disabled="!steps.length || isEnd" @click="next">下一步</el-button>
      <el-button @click="reset">重置</el-button>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import AppIcon from '../../components/AppIcon.vue'

interface SimNode { key: string; type: string; name: string }
interface SimEdge { id: string; source: string; target: string; label?: string; condition?: string | null }
interface SimStep { key: string; viaEdgeId?: string; viaLabel?: string; parallel?: boolean }
interface SimHighlight {
  activeKey: string | null
  visitedKeys: string[]
  visitedEdgeIds: string[]
}

const props = defineProps<{
  modelValue: boolean
  nodes: SimNode[]
  edges: SimEdge[]
}>()
const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'highlight', value: SimHighlight): void
}>()

const MAX_STEPS = 50
const steps = ref<SimStep[]>([])
const cursor = ref(0)
const limitHit = ref(false)

const nodeMap = computed(() => new Map<string, SimNode>((props.nodes || []).map(n => [String(n.key), n])))
const startKey = computed(() => (props.nodes || []).find(n => n.type === 'START')?.key || null)
const startName = computed(() => (startKey.value ? nodeName(startKey.value) : '未配置'))
const nodeName = (key: string): string => nodeMap.value.get(key)?.name || key
const typeLabel = (t: string): string => ({
  START: '开始', END: '结束', APPROVAL: '审批', HANDLE: '处理', CC: '抄送',
  SERVICE: '服务', EXCLUSIVE_GATEWAY: '排他网关', PARALLEL_GATEWAY: '并行网关'
} as any)[t] || t

const currentStep = computed(() => steps.value[cursor.value] || null)
const currentNode = computed(() => currentStep.value ? nodeMap.value.get(currentStep.value.key) || null : null)
const outgoing = computed<SimEdge[]>(() => {
  if (!currentStep.value) return []
  return (props.edges || []).filter(e => e.source === currentStep.value!.key)
})
const isChoice = computed(() => currentNode.value?.type === 'EXCLUSIVE_GATEWAY' && outgoing.value.length > 1)
const isParallel = computed(() => currentNode.value?.type === 'PARALLEL_GATEWAY' && outgoing.value.length > 1)
const isEnd = computed(() => !currentNode.value || currentNode.value.type === 'END' || outgoing.value.length === 0)

const branchLabel = (edge: SimEdge): string => {
  const condition = String(edge.condition || '').trim()
  if (condition) return condition
  const label = String(edge.label || '').trim()
  if (label && label !== `${edge.source} → ${edge.target}`) return label
  return nodeName(edge.target)
}

/** 同步高亮：当前节点 + 已经过的节点 + 已经过的连线 */
const emitHighlight = () => {
  const visited = steps.value.slice(0, cursor.value + 1)
  emit('highlight', {
    activeKey: visited[visited.length - 1]?.key || null,
    visitedKeys: Array.from(new Set(visited.map(s => s.key))),
    visitedEdgeIds: Array.from(new Set(visited.map(s => s.viaEdgeId).filter(Boolean) as string[]))
  })
}

const reset = () => {
  limitHit.value = false
  steps.value = startKey.value ? [{ key: startKey.value }] : []
  cursor.value = 0
  if (!startKey.value) ElMessage.warning('未找到开始节点，请先在画布中标记 START 节点')
  emitHighlight()
}

/** 往前推进：parallel 时一次性加入全部分支；重新选择分支时截断未来步骤 */
const advance = (edge?: SimEdge) => {
  if (!currentStep.value || isEnd.value) return
  if (steps.value.length >= MAX_STEPS) {
    limitHit.value = true
    ElMessage.warning('检测到可能的环路，推演已停止')
    return
  }
  let chosen: SimEdge[] = []
  if (isParallel.value) {
    chosen = [...outgoing.value]
  } else if (edge) {
    chosen = [edge]
  } else if (outgoing.value.length === 1) {
    chosen = [outgoing.value[0]]
  } else {
    ElMessage.info('请选择一条分支继续')
    return
  }
  const additions: SimStep[] = chosen.slice(0, MAX_STEPS - steps.value.length).map(e => ({
    key: e.target,
    viaEdgeId: e.id,
    viaLabel: branchLabel(e),
    parallel: isParallel.value
  }))
  if (!additions.length) {
    limitHit.value = true
    ElMessage.warning('检测到可能的环路，推演已停止')
    return
  }
  steps.value = [...steps.value.slice(0, cursor.value + 1), ...additions]
  cursor.value = steps.value.length - 1
  if (steps.value.length >= MAX_STEPS) {
    limitHit.value = true
    ElMessage.warning('检测到可能的环路，推演已停止')
  }
  emitHighlight()
}

const next = () => {
  if (isEnd.value) {
    ElMessage.info('流程已结束，可点击「重置」重新推演')
    return
  }
  if (isParallel.value) {
    advance()
    return
  }
  if (outgoing.value.length > 1) {
    ElMessage.info('排他网关有多条分支，请点击右侧分支按钮')
    return
  }
  advance(outgoing.value[0])
}

const prev = () => {
  if (cursor.value > 0) {
    cursor.value -= 1
    emitHighlight()
  }
}

const jumpTo = (index: number) => {
  if (index < 0 || index >= steps.value.length) return
  cursor.value = index
  emitHighlight()
}

watch([steps, cursor], emitHighlight, { deep: true })
watch(() => props.modelValue, (visible: boolean) => {
  if (visible) reset()
})
</script>

<style scoped>
.sim-body { min-height: 340px; }
.sim-tip { font-size: 12px; color: var(--mfp-color-text-secondary); background: var(--mfp-color-bg-muted); border: 1px solid var(--mfp-color-border); border-radius: var(--mfp-radius-md); padding: 8px 10px; margin-bottom: 12px; }
.sim-columns { display: flex; gap: 12px; }
.sim-panel { flex: 1; min-width: 0; border: 1px solid var(--mfp-color-border); border-radius: var(--mfp-radius-md); padding: 10px; }
.sim-panel-title { font-size: 13px; font-weight: var(--mfp-font-weight-semibold); color: var(--mfp-color-text-primary); margin-bottom: 8px; display: flex; justify-content: space-between; align-items: center; }
.sim-count { font-size: 11px; font-weight: var(--mfp-font-weight-normal); color: var(--mfp-color-text-tertiary); }
.sim-empty { font-size: 12px; color: var(--mfp-color-text-tertiary); line-height: 1.6; }
.sim-path { max-height: 300px; overflow-y: auto; }
.sim-step { display: flex; align-items: center; gap: 6px; padding: 6px 8px; border-radius: var(--mfp-radius-sm); font-size: 12px; color: var(--mfp-color-text-secondary); cursor: pointer; margin-bottom: 4px; }
.sim-step:hover { background: var(--mfp-color-bg-hover); }
.sim-step.is-done { color: var(--mfp-color-success); background: var(--mfp-color-success-bg); }
.sim-step.is-active { color: var(--mfp-color-primary); background: var(--mfp-color-primary-bg); outline: 1px solid var(--mfp-color-primary-border); }
.sim-step.is-future { color: var(--mfp-color-text-tertiary); }
.sim-step-mark { width: 16px; text-align: center; flex-shrink: 0; }
.sim-step-name { font-weight: var(--mfp-font-weight-medium); }
.sim-step-tag { font-size: 10px; color: var(--mfp-color-warning); }
.sim-step-via { margin-left: auto; font-size: 10px; color: var(--mfp-color-text-tertiary); max-width: 110px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.sim-node-info { padding: 8px 10px; background: var(--mfp-color-bg-muted); border-radius: var(--mfp-radius-sm); margin-bottom: 10px; }
.sim-node-name { font-size: 13px; font-weight: var(--mfp-font-weight-semibold); color: var(--mfp-color-text-primary); }
.sim-node-type { font-size: 11px; color: var(--mfp-color-text-tertiary); margin-top: 2px; }
.sim-branch-hint { font-size: 11px; color: var(--mfp-color-text-secondary); margin-bottom: 8px; }
.sim-branch { display: flex; align-items: center; gap: 6px; width: 100%; text-align: left; padding: 8px 10px; margin-bottom: 6px; background: var(--mfp-color-bg-card); color: var(--mfp-color-text-primary); border: 1px solid var(--mfp-color-border); border-radius: var(--mfp-radius-sm); font-size: 12px; cursor: pointer; font-family: inherit; }
.sim-branch:hover { border-color: var(--mfp-color-primary); color: var(--mfp-color-primary); }
.sim-branch-picked { border-color: var(--mfp-color-primary); color: var(--mfp-color-primary); background: var(--mfp-color-primary-bg); }
.sim-warning { margin-top: 10px; font-size: 12px; color: var(--mfp-color-danger); background: var(--mfp-color-danger-bg); border: 1px solid var(--mfp-color-danger-border); border-radius: var(--mfp-radius-sm); padding: 8px 10px; }
.sim-footer-note { float: left; font-size: 11px; color: var(--mfp-color-text-tertiary); line-height: 32px; }
</style>
