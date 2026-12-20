<template>
  <div
    class="wf-node"
    :class="{
      selected,
      start: data.type === 'START',
      end: data.type === 'END',
      gateway: data.type === 'EXCLUSIVE_GATEWAY',
      'has-parent': !!data.parentKey,
      'sim-active': !!data.__simActive,
      'sim-visited': !!data.__simVisited
    }"
  >
    <Handle v-if="data.type !== 'START'" type="target" :position="Position.Left" class="wf-handle" />
    <div v-if="data.type !== 'EXCLUSIVE_GATEWAY'" class="n-name">{{ data.name || data.key }}</div>
    <div v-else class="n-name u-text-center"><AppIcon name="Position" /></div>
    <div class="n-type">{{ typeLabel(data.type) }}</div>
    <div v-if="data.subFlow?.procKey" class="n-subflow u-text-xs">↳ 子流程: {{ data.subFlow.procKey }}</div>
    <div v-if="data.parentKey" class="n-parent u-text-xs">层级: {{ data.parentKey }}</div>
    <div v-if="data.type === 'APPROVAL' || data.type === 'HANDLE'" class="n-meta">
      处理人: {{ assigneeText(data) }}<br>
      <span v-if="data.formKey">表单: {{ data.formKey }}</span>
    </div>
    <div class="n-ops nodrag" @mousedown.stop>
      <el-dropdown trigger="click" @command="onCmd">
        <span>⋯</span>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="del" divided>删除节点</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
    <Handle v-if="data.type !== 'END'" type="source" :position="Position.Right" class="wf-handle" />
  </div>
</template>

<script setup lang="ts">
import { Handle, Position, useVueFlow } from '@vue-flow/core'
import { ElMessage } from 'element-plus'
import AppIcon from '../../components/AppIcon.vue'

const props = defineProps<{ id: string; data: any; selected?: boolean }>()
const { removeNodes } = useVueFlow()

const typeLabel = (t: string) => ({
  START: '开始', END: '结束', APPROVAL: '审批', HANDLE: '处理', CC: '抄送',
  SERVICE: '服务', EXCLUSIVE_GATEWAY: '排他网关', PARALLEL_GATEWAY: '并行网关'
} as any)[t] || t

const assigneeText = (n: any) => {
  const a = n.assignee
  if (!a) return '未配置'
  const label = { FIXED_USER: '人员', FORM_FIELD: '表单字段', ROLE: '角色', GROUP: '群组', CONDITION: '条件', INITIATOR: '发起人' }[a.type] || a.type
  return `${label}${a.value ? ':' + a.value : ''} · ${a.policy || 'ANY'}`
}

const onCmd = (cmd: string) => {
  if (cmd !== 'del') return
  if (props.data.type === 'START' || props.data.type === 'END') {
    ElMessage.warning('开始/结束节点不可删除')
    return
  }
  removeNodes([props.id], true)
}
</script>

<style scoped>
.wf-node {
  position: relative;
  width: 168px;
  background: var(--mfp-color-bg-card);
  border: 1.5px solid var(--mfp-color-primary);
  border-radius: 8px;
  padding: 8px 10px;
  font-size: 12px;
  box-shadow: var(--mfp-shadow-sm);
  cursor: grab;
  user-select: none;
  transition: box-shadow var(--mfp-motion-fast) var(--mfp-motion-easing);
}
.wf-node.start, .wf-node.end { border-radius: 20px; width: 110px; text-align: center; }
.wf-node.start { border-color: var(--mfp-color-success); }
.wf-node.end { border-color: var(--mfp-color-text-tertiary); }
.wf-node.selected { outline: 2px solid var(--mfp-color-primary); outline-offset: 2px; }
.wf-node.gateway { border-color: var(--mfp-color-warning); }
.wf-node.has-parent { border-left: 4px solid var(--mfp-color-info); }
.wf-node.sim-visited:not(.sim-active) { border-color: var(--mfp-color-success); }
.wf-node.sim-active { outline: 3px solid var(--mfp-color-primary); outline-offset: 3px; box-shadow: var(--mfp-shadow-focus); }
.n-name { font-size: 13px; font-weight: 600; }
.n-type { font-size: 11px; color: var(--mfp-color-text-tertiary); }
.n-subflow { font-size: 11px; color: var(--mfp-color-warning); margin-top: 2px; }
.n-parent { font-size: 11px; color: var(--mfp-color-text-tertiary); margin-top: 2px; }
.n-meta { font-size: 11px; color: var(--mfp-color-text-secondary); margin-top: 3px; line-height: 1.5; }
.n-ops { position: absolute; right: 6px; top: 4px; cursor: pointer; }
.wf-handle { width: 10px; height: 10px; background: var(--mfp-color-primary); border: 2px solid var(--mfp-color-bg-card); }
</style>
