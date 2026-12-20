<template>
  <div class="instance-view">
    <AppTopbar show-brand with-breadcrumb :crumb-tail="instance ? instance.id : ''" />
    <div class="view-body">
      <!-- 左侧：流程导航（宽度可拖拽，内容可滚动） -->
      <aside class="flow-nav" :style="{ width: navWidth + 'px' }">
        <div class="nav-head">
          <div class="nav-title">
            <span>流程导航</span>
            <el-popover placement="bottom-start" :width="280" trigger="click" popper-class="icon-legend-popper">
              <template #reference>
                <button class="legend-btn" type="button" title="图标说明">
                  <AppIcon name="Notebook" :size="14" />
                </button>
              </template>
              <div class="legend">
                <div class="legend-title">图标说明</div>
                <div v-for="item in LEGEND" :key="item.key" class="legend-row">
                  <span class="legend-icon" :class="'st-' + item.key">
                    <AppIcon :name="item.icon" :size="12" />
                  </span>
                  <span class="legend-text">{{ item.text }}</span>
                  <span class="legend-desc">{{ item.desc }}</span>
                </div>
              </div>
            </el-popover>
          </div>
        </div>

        <el-scrollbar class="nav-scroll">
          <div class="nav-tree">
            <NodeTree v-if="nodes.length" :nodes="nodes" @select="onSelectNode" />
            <el-empty v-else-if="!navLoading" description="暂无节点数据" :image-size="60" />
            <div v-else class="u-text-center muted u-text-sm nav-loading">节点加载中…</div>
          </div>
        </el-scrollbar>

        <!-- 底部：流程记录入口 -->
        <div class="nav-foot">
          <button
            class="record-entry"
            :class="{ 'record-entry--active': activeView === 'record' }"
            type="button"
            @click="onSelectRecord"
          >
            <AppIcon name="Tickets" :size="15" />
            <span>流程记录</span>
          </button>
        </div>

        <!-- 宽度拖拽手柄 -->
        <div class="nav-resizer" :class="{ 'nav-resizer--active': resizing }" @mousedown="startResize"></div>
      </aside>

      <!-- 右侧：详情内容 -->
      <main class="instance-main">
        <div class="instance-content">
          <InstanceDetail
            standalone
            :selected-node-key="activeView === 'node' ? selectedNodeKey : null"
            :record-mode="activeView === 'record'"
            @loaded="onLoaded"
          />
        </div>
      </main>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import { useRouter } from 'vue-router'
import { defDetail } from '../../api'
import { safeJsonParse } from '../../utils/format'
import InstanceDetail from './InstanceDetail.vue'
import AppIcon from '../../components/AppIcon.vue'
import AppTopbar from '../../layouts/AppTopbar.vue'
import NodeTree from './NodeTree.vue'

const router = useRouter()
const navLoading = ref(false)
const nodes = ref<any[]>([])
const instance = ref<any>(null)

/** 左侧导航宽度：可拖拽，范围 200 ~ 520，持久化到 localStorage */
const NAV_WIDTH_KEY = 'mfp-instance-nav-width'
const NAV_MIN = 200
const NAV_MAX = 520
const navWidth = ref(Number(localStorage.getItem(NAV_WIDTH_KEY)) || 260)
const resizing = ref(false)

/** 当前右侧视图：节点详情 / 流程记录 */
const activeView = ref<'node' | 'record'>('node')
const selectedNodeKey = ref<string | null>(null)

const LEGEND = [
  { key: 'wait', icon: 'Timer', text: '未开始', desc: '尚未流转到该节点' },
  { key: 'running', icon: 'Loading', text: '进行中', desc: '当前正在处理的节点' },
  { key: 'done', icon: 'CircleCheck', text: '已完成', desc: '该节点已处理完成' },
  { key: 'rejected', icon: 'CircleClose', text: '驳回', desc: '该节点被驳回' },
  { key: 'combined', icon: 'Operation', text: '组合节点', desc: '网关 / 分支组合节点' },
  { key: 'stopped', icon: 'Remove', text: '停止', desc: '流程已撤单或终止' },
  { key: 'suspended', icon: 'VideoPause', text: '挂起', desc: '节点被挂起暂停' }
]

/** 给顶层节点补序号（1、2、3…），子节点无序号 */
const withIndex = (list: any[]): any[] => list.map((n, i) => ({
  ...n,
  index: String(i + 1),
  children: n.children?.length ? withIndexKeepChild(n.children) : n.children
}))
const withIndexKeepChild = (list: any[]): any[] => list.map(n => ({
  ...n,
  children: n.children?.length ? withIndexKeepChild(n.children) : n.children
}))

/** 扁平节点兜底：详情接口未返回 nodeTree 时，从流程定义构建单层树并推导状态 */
const fallbackFromFlat = (flat: any[], data: any): any[] => {
  const traced = new Set<string>((data.trace || []).map((t: any) => t.nodeKey).filter(Boolean))
  const current = data.instance?.currentNode
  const terminated = data.instance?.status === 'TERMINATED'
  return flat.map((n: any, i: number) => ({
    key: n.key,
    name: n.name || n.key,
    type: n.type,
    status: terminated ? 'TERMINATED' : n.key === current ? 'CURRENT' : traced.has(n.key) ? 'DONE' : 'WAIT',
    parentKey: n.parentKey,
    index: String(i + 1),
    tag: n.tag,
    tagColor: n.tagColor,
    description: n.description,
    children: []
  }))
}

/** 默认选中当前节点，没有则选第一个 */
const pickDefaultNode = (list: any[]): string | null => {
  const flat: any[] = []
  const walk = (arr: any[]) => arr.forEach(n => { flat.push(n); if (n.children?.length) walk(n.children) })
  walk(list)
  const current = flat.find(n => n.status === 'CURRENT' || n.status === 'RUNNING')
  return (current || flat[0])?.key ?? null
}

const onLoaded = async (data: any) => {
  instance.value = data.instance || null
  activeView.value = 'node'

  // 优先用后端返回的层级树
  if (Array.isArray(data.nodeTree) && data.nodeTree.length) {
    nodes.value = withIndex(data.nodeTree)
    selectedNodeKey.value = pickDefaultNode(nodes.value)
    return
  }

  // 兜底：从流程定义构建扁平树（兼容旧后端/未部署新接口）
  const definitionId = data.instance?.definitionId
  if (!definitionId) return
  navLoading.value = true
  try {
    const def: any = await defDetail(definitionId)
    const model = safeJsonParse<any>(def.content, {})
    nodes.value = fallbackFromFlat(Array.isArray(model.nodes) ? model.nodes : [], data)
    selectedNodeKey.value = pickDefaultNode(nodes.value)
  } catch {
    // 节点导航加载失败时留空，不影响详情主体
  } finally {
    navLoading.value = false
  }
}

const onSelectNode = (node: any) => {
  activeView.value = 'node'
  selectedNodeKey.value = node.key
}

const onSelectRecord = () => {
  activeView.value = 'record'
}

/* ---------------- 拖拽调整左侧宽度 ---------------- */
let startX = 0
let startWidth = 0

const onResizeMove = (ev: MouseEvent) => {
  const next = Math.min(NAV_MAX, Math.max(NAV_MIN, startWidth + (ev.clientX - startX)))
  navWidth.value = next
}
const stopResize = () => {
  resizing.value = false
  document.removeEventListener('mousemove', onResizeMove)
  document.removeEventListener('mouseup', stopResize)
  document.body.classList.remove('nav-resizing')
  localStorage.setItem(NAV_WIDTH_KEY, String(navWidth.value))
}
const startResize = (ev: MouseEvent) => {
  resizing.value = true
  startX = ev.clientX
  startWidth = navWidth.value
  document.body.classList.add('nav-resizing')
  document.addEventListener('mousemove', onResizeMove)
  document.addEventListener('mouseup', stopResize)
}
onBeforeUnmount(stopResize)

/** 保留供返回按钮使用（独立页无返回按钮，面包屑由顶栏承载） */
void router
</script>

<style scoped>
.instance-view { display: flex; flex-direction: column; min-height: 100vh; background: var(--mfp-color-bg-page); }
.view-body { display: flex; flex: 1; min-height: 0; }

/* 左侧导航 */
.flow-nav {
  flex-shrink: 0;
  background: var(--mfp-color-bg-card);
  border-right: 1px solid var(--mfp-color-border);
  display: flex;
  flex-direction: column;
  position: sticky;
  top: var(--mfp-layout-topbar-height);
  height: calc(100vh - var(--mfp-layout-topbar-height));
  min-width: 0;
}
.nav-head { padding: var(--mfp-space-3) var(--mfp-space-4); border-bottom: 1px solid var(--mfp-color-border); }
.nav-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--mfp-space-2);
  font-size: var(--mfp-font-size-md);
  font-weight: var(--mfp-font-weight-semibold);
  color: var(--mfp-color-text-primary);
}
.legend-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border: 1px solid var(--mfp-color-border);
  border-radius: var(--mfp-radius-sm);
  background: var(--mfp-color-bg-card);
  color: var(--mfp-color-text-secondary);
  cursor: pointer;
  transition: color var(--mfp-motion-fast) var(--mfp-motion-easing), border-color var(--mfp-motion-fast) var(--mfp-motion-easing);
}
.legend-btn:hover { color: var(--mfp-color-primary); border-color: var(--mfp-color-primary-border); }

.nav-scroll { flex: 1; min-height: 0; }
.nav-tree { padding: var(--mfp-space-3) var(--mfp-space-2) var(--mfp-space-3) var(--mfp-space-3); }
.nav-loading { padding: var(--mfp-space-6) 0; }

/* 底部流程记录入口 */
.nav-foot { border-top: 1px solid var(--mfp-color-border); padding: var(--mfp-space-2); }
.record-entry {
  display: flex;
  align-items: center;
  gap: var(--mfp-space-2);
  width: 100%;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: var(--mfp-radius-md);
  background: transparent;
  color: var(--mfp-color-text-primary);
  font-size: var(--mfp-font-size-base);
  cursor: pointer;
  transition: background var(--mfp-motion-fast) var(--mfp-motion-easing), color var(--mfp-motion-fast) var(--mfp-motion-easing);
}
.record-entry:hover { background: var(--mfp-color-bg-hover); color: var(--mfp-color-primary); }
.record-entry--active { background: var(--mfp-color-primary-bg); color: var(--mfp-color-primary); font-weight: var(--mfp-font-weight-semibold); }

/* 拖拽手柄 */
.nav-resizer {
  position: absolute;
  top: 0;
  right: -3px;
  width: 6px;
  height: 100%;
  cursor: col-resize;
  z-index: 5;
  background: transparent;
  transition: background var(--mfp-motion-fast) var(--mfp-motion-easing);
}
.nav-resizer:hover,
.nav-resizer--active { background: var(--mfp-color-primary); opacity: .35; }

.instance-main { flex: 1; min-width: 0; display: flex; flex-direction: column; }
.instance-content { padding: var(--mfp-space-4) var(--mfp-space-5); flex: 1; }

/* 图标说明弹层内容（非 scoped 覆盖需要写在 popper-class 上，这里用普通样式即可穿透） */
</style>

<style>
.icon-legend-popper { padding: var(--mfp-space-3) !important; }
.icon-legend-popper .legend { display: flex; flex-direction: column; gap: var(--mfp-space-2); }
.icon-legend-popper .legend-title { font-size: var(--mfp-font-size-sm); font-weight: var(--mfp-font-weight-semibold); color: var(--mfp-color-text-primary); margin-bottom: var(--mfp-space-1); }
.icon-legend-popper .legend-row { display: flex; align-items: center; gap: var(--mfp-space-2); font-size: var(--mfp-font-size-sm); }
.icon-legend-popper .legend-icon {
  display: inline-flex; align-items: center; justify-content: center;
  width: 24px; height: 24px; border-radius: 50%;
  border: 1.5px solid var(--mfp-color-border); background: var(--mfp-color-bg-card); color: var(--mfp-color-text-tertiary);
  flex-shrink: 0;
}
.icon-legend-popper .legend-icon.st-running { border-color: var(--mfp-color-primary); background: var(--mfp-color-primary); color: var(--mfp-color-text-on-primary); }
.icon-legend-popper .legend-icon.st-done { border-color: var(--mfp-color-success); background: var(--mfp-color-success-bg); color: var(--mfp-color-success); }
.icon-legend-popper .legend-icon.st-rejected { border-color: var(--mfp-color-danger); background: var(--mfp-color-danger-bg); color: var(--mfp-color-danger); }
.icon-legend-popper .legend-icon.st-combined { border-color: var(--mfp-color-warning); background: var(--mfp-color-warning-bg); color: var(--mfp-color-warning); border-style: dashed; }
.icon-legend-popper .legend-icon.st-stopped { border-color: var(--mfp-color-info); background: var(--mfp-color-info-bg); color: var(--mfp-color-info); }
.icon-legend-popper .legend-icon.st-suspended { border-color: var(--mfp-color-warning); background: var(--mfp-color-bg-card); color: var(--mfp-color-warning); border-style: dotted; }
.icon-legend-popper .legend-text { width: 56px; flex-shrink: 0; color: var(--mfp-color-text-primary); font-weight: var(--mfp-font-weight-medium); }
.icon-legend-popper .legend-desc { color: var(--mfp-color-text-tertiary); font-size: var(--mfp-font-size-xs); }
</style>
