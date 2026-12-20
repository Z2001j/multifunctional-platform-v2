<template>
  <div class="node-tree">
    <div v-for="(node, i) in nodes" :key="node.key || i" class="tree-row">
      <!-- 左列：连接线 + 状态图标 -->
      <div class="rail">
        <span v-if="i > 0 || depth > 0" class="rail-v" :class="lineClass(node)"></span>
        <span class="rail-h" :class="lineClass(node)"></span>
        <span class="node-icon" :class="[iconClass(node), { 'node-icon--sub': depth > 0 }]">
          <AppIcon :name="iconName(node)" :size="depth > 0 ? 11 : 13" />
        </span>
      </div>

      <!-- 右列：节点名称 + 标签 -->
      <div class="node-body">
        <div class="node-label-wrap">
          <el-tooltip placement="right" :show-after="260" :hide-after="60" popper-class="node-tip-popper">
            <template #content>
              <div class="node-tip">
                <div class="node-tip-line node-tip-name">{{ node.name || node.key }}</div>
                <div class="node-tip-line node-tip-meta">
                  <span class="node-tip-status" :class="'st-' + statusKey(node)">{{ statusText(node) }}</span>
                  <span v-if="hasTag(node)" class="node-tip-tag" :class="'tag-' + tagColorOf(node)">{{ node.tag }}</span>
                </div>
                <div class="node-tip-line node-tip-desc">{{ node.description || '暂无节点说明' }}</div>
              </div>
            </template>
            <div
              class="node-label"
              :class="labelClass(node)"
              @click="onSelect(node)"
            >
              <span class="node-name">{{ node.name || node.key }}</span>
              <span v-if="hasTag(node)" class="node-tag" :class="'tag-' + tagColorOf(node)">{{ node.tag }}</span>
            </div>
          </el-tooltip>
        </div>

        <NodeTree
          v-if="node.children && node.children.length"
          :nodes="node.children"
          :depth="depth + 1"
          :parent-status="node.status"
          @select="onSelect"
        />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import AppIcon from '../../components/AppIcon.vue'

defineOptions({ name: 'NodeTree' })

const props = withDefaults(defineProps<{
  nodes: any[]
  depth?: number
  parentStatus?: string
}>(), { depth: 0 })

const emit = defineEmits<{ (e: 'select', node: any): void }>()

/** 状态归一化：后端返回 CURRENT/DONE/WAIT/TERMINATED/COMPLETED/RUNNING 等 */
function statusKey(node: any): string {
  if (node.type === 'SUBFLOW' && node.instanceId) {
    return ({ RUNNING: 'RUNNING', COMPLETED: 'DONE', TERMINATED: 'STOPPED' } as any)[node.status] || 'WAIT'
  }
  switch (node.status) {
    case 'CURRENT':
    case 'RUNNING': return 'RUNNING'
    case 'DONE':
    case 'COMPLETED': return 'DONE'
    case 'REJECTED': return 'REJECTED'
    case 'TERMINATED':
    case 'STOPPED': return 'STOPPED'
    case 'SUSPENDED': return 'SUSPENDED'
    default: return 'WAIT'
  }
}

const STATUS_META: Record<string, { icon: string, text: string }> = {
  WAIT: { icon: 'Timer', text: '未开始' },
  RUNNING: { icon: 'Loading', text: '进行中' },
  DONE: { icon: 'CircleCheck', text: '已完成' },
  REJECTED: { icon: 'CircleClose', text: '驳回' },
  COMBINED: { icon: 'Operation', text: '组合节点' },
  STOPPED: { icon: 'Remove', text: '停止' },
  SUSPENDED: { icon: 'VideoPause', text: '挂起' }
}

/** 组合节点：组合网关类节点（排他/并行网关）统一用组合图标表达 */
function isCombined(node: any): boolean {
  return node.type === 'EXCLUSIVE_GATEWAY' || node.type === 'PARALLEL_GATEWAY' || node.type === 'GATEWAY'
}

function statusText(node: any): string {
  if (isCombined(node)) return STATUS_META.COMBINED.text
  return (STATUS_META[statusKey(node)] || STATUS_META.WAIT).text
}

function iconName(node: any): string {
  if (isCombined(node)) return STATUS_META.COMBINED.icon
  return (STATUS_META[statusKey(node)] || STATUS_META.WAIT).icon
}

const iconClass = (node: any) => ({
  'st-wait': !isCombined(node) && statusKey(node) === 'WAIT',
  'st-running': !isCombined(node) && statusKey(node) === 'RUNNING',
  'st-done': !isCombined(node) && statusKey(node) === 'DONE',
  'st-rejected': !isCombined(node) && statusKey(node) === 'REJECTED',
  'st-combined': isCombined(node),
  'st-stopped': !isCombined(node) && statusKey(node) === 'STOPPED',
  'st-suspended': !isCombined(node) && statusKey(node) === 'SUSPENDED'
})

const hasTag = (node: any): boolean => !!(node.tag && String(node.tag).trim())

const TAG_COLOR_SET = ['primary', 'success', 'warning', 'danger', 'info']
function tagColorOf(node: any): string {
  const c = String(node.tagColor || '').trim().toLowerCase()
  return TAG_COLOR_SET.includes(c) ? c : 'primary'
}

const lineClass = (node: any) => ({
  'line-done': statusKey(node) === 'DONE',
  'line-wait': statusKey(node) === 'WAIT' || statusKey(node) === 'RUNNING'
})

const labelClass = (node: any) => ({
  'label-wait': statusKey(node) === 'WAIT',
  'label-running': statusKey(node) === 'RUNNING',
  'label-done': statusKey(node) === 'DONE',
  'label-stopped': statusKey(node) === 'STOPPED',
  'label-main': props.depth === 0
})

function onSelect(node: any): void {
  emit('select', node)
}
</script>

<style scoped>
.node-tree { display: flex; flex-direction: column; }
.tree-row { display: flex; align-items: flex-start; }

/* 左列轨道 */
.rail { position: relative; width: 30px; flex-shrink: 0; align-self: stretch; display: flex; justify-content: center; }
.rail-v { position: absolute; top: 0; bottom: 0; width: 2px; left: 14px; }
.rail-h { position: absolute; top: 16px; left: 15px; right: 0; height: 2px; }
.node-icon {
  position: relative;
  z-index: 1;
  margin-top: 4px;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  border: 1.5px solid var(--mfp-color-border);
  background: var(--mfp-color-bg-card);
  color: var(--mfp-color-text-tertiary);
}
.node-icon--sub { width: 22px; height: 22px; margin-top: 6px; }

/* 7 种状态图标配色（全部走语义 token） */
.node-icon.st-wait { border-color: var(--mfp-color-border-strong); background: var(--mfp-color-bg-card); color: var(--mfp-color-text-tertiary); }
.node-icon.st-running { border-color: var(--mfp-color-primary); background: var(--mfp-color-primary); color: var(--mfp-color-text-on-primary); box-shadow: 0 0 0 4px var(--mfp-color-primary-bg); }
.node-icon.st-done { border-color: var(--mfp-color-success); background: var(--mfp-color-success-bg); color: var(--mfp-color-success); }
.node-icon.st-rejected { border-color: var(--mfp-color-danger); background: var(--mfp-color-danger-bg); color: var(--mfp-color-danger); }
.node-icon.st-combined { border-color: var(--mfp-color-warning); background: var(--mfp-color-warning-bg); color: var(--mfp-color-warning); border-style: dashed; }
.node-icon.st-stopped { border-color: var(--mfp-color-info); background: var(--mfp-color-info-bg); color: var(--mfp-color-info); }
.node-icon.st-suspended { border-color: var(--mfp-color-warning); background: var(--mfp-color-bg-card); color: var(--mfp-color-warning); border-style: dotted; }

/* 连接线颜色 */
.line-done { background: var(--mfp-color-success); }
.line-wait { background: var(--mfp-color-border); }

/* 右列 */
.node-body { flex: 1; min-width: 0; padding: 2px 0 10px var(--mfp-space-2); }
.node-label-wrap { min-width: 0; }
.node-label {
  display: flex;
  align-items: center;
  gap: var(--mfp-space-2);
  min-height: 30px;
  font-size: var(--mfp-font-size-base);
  color: var(--mfp-color-text-primary);
  line-height: 30px;
  cursor: pointer;
  border-radius: var(--mfp-radius-sm);
  padding: 0 var(--mfp-space-2) 0 var(--mfp-space-1);
  transition: background var(--mfp-motion-fast) var(--mfp-motion-easing);
}
.node-label:hover { background: var(--mfp-color-bg-hover); }
.node-name { flex: 0 1 auto; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.label-main { font-weight: var(--mfp-font-weight-semibold); }
.label-wait { color: var(--mfp-color-text-secondary); }
.label-running { color: var(--mfp-color-primary); font-weight: var(--mfp-font-weight-semibold); }
.label-done { color: var(--mfp-color-text-primary); }
.label-stopped { color: var(--mfp-color-text-tertiary); text-decoration: line-through; }

/* 节点标签（设计器配置的颜色） */
.node-tag {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  height: 18px;
  padding: 0 6px;
  border-radius: var(--mfp-radius-sm);
  border: 1px solid transparent;
  font-size: var(--mfp-font-size-xs);
  font-weight: var(--mfp-font-weight-medium);
  line-height: 16px;
  white-space: nowrap;
}
.tag-primary { background: var(--mfp-color-primary-bg); color: var(--mfp-color-primary); border-color: var(--mfp-color-primary-border); }
.tag-success { background: var(--mfp-color-success-bg); color: var(--mfp-color-success); border-color: var(--mfp-color-success-border); }
.tag-warning { background: var(--mfp-color-warning-bg); color: var(--mfp-color-warning); border-color: var(--mfp-color-warning-border); }
.tag-danger { background: var(--mfp-color-danger-bg); color: var(--mfp-color-danger); border-color: var(--mfp-color-danger-border); }
.tag-info { background: var(--mfp-color-info-bg); color: var(--mfp-color-info); border-color: var(--mfp-color-info-border); }

/* 悬停提示：节点名 / 状态+标签 / 说明 三行 */
.node-tip { max-width: 280px; display: flex; flex-direction: column; gap: 4px; }.node-tip-line { line-height: 1.5; }
.node-tip-name { font-size: var(--mfp-font-size-md); font-weight: var(--mfp-font-weight-semibold); }
.node-tip-meta { display: flex; align-items: center; gap: 6px; font-size: var(--mfp-font-size-sm); }
.node-tip-status { font-weight: var(--mfp-font-weight-medium); }
.node-tip-status.st-wait { color: var(--mfp-color-text-tertiary); }
.node-tip-status.st-running { color: var(--mfp-color-primary); }
.node-tip-status.st-done { color: var(--mfp-color-success); }
.node-tip-status.st-rejected { color: var(--mfp-color-danger); }
.node-tip-status.st-stopped { color: var(--mfp-color-info); }
.node-tip-status.st-suspended { color: var(--mfp-color-warning); }
.node-tip-tag {
  display: inline-flex;
  align-items: center;
  height: 18px;
  padding: 0 6px;
  border-radius: var(--mfp-radius-sm);
  border: 1px solid transparent;
  font-size: var(--mfp-font-size-xs);
}
.node-tip-desc { font-size: var(--mfp-font-size-sm); color: var(--mfp-color-text-secondary); word-break: break-word; }
</style>
