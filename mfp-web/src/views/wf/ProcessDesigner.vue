<template>
  <div class="designer-page">
    <!-- 顶栏 -->
    <div class="d-topbar">
      <el-button text @click="$router.back()">← 返回</el-button>
      <b>{{ def?.name }}（v{{ def?.version }} · {{ statusText }}）</b>
      <div class="u-flex-1"></div>
      <el-button @click="fitCanvas">适应画布</el-button>
      <el-button :disabled="!undoStack.length" title="Ctrl+Z" @click="undo">↶ 撤销</el-button>
      <el-button :disabled="!redoStack.length" title="Ctrl+Y / Ctrl+Shift+Z" @click="redo">↷ 重做</el-button>
      <el-button @click="autoLayout" title="dagre 自动布局"><AppIcon name="Grid" /> 自动布局</el-button>
      <el-button @click="compareVisible = true"><AppIcon name="Connection" /> 版本对比</el-button>
      <el-button @click="openSimulator"><AppIcon name="Promotion" /> 模拟运行</el-button>
      <el-button @click="exportSvg"><AppIcon name="Download" /> 导出 SVG</el-button>
      <el-button @click="guideVisible = true"><AppIcon name="Notebook" /> 操作指引</el-button>
      <el-button @click="doValidate" :loading="validating">校验</el-button>
      <el-button @click="doSave" :loading="saving" :disabled="def?.status === 'PUBLISHED'">保存草稿</el-button>
      <el-button type="primary" @click="doPublish" :disabled="def?.status === 'PUBLISHED'">发布</el-button>
    </div>

    <div class="d-body">
      <!-- 左：节点库 -->
      <div class="palette">
        <div class="palette-title">节点库（拖入画布 / 点击添加）</div>
        <div
          v-for="p in palette"
          :key="p.type"
          class="palette-item"
          draggable="true"
          @dragstart="onPaletteDragStart($event, p)"
          @click="addNode(p)"
        >
          <span class="sw" :style="{ borderColor: p.color }"></span>{{ p.label }}
        </div>
        <el-divider />
        <div class="palette-title">操作说明</div>
        <div class="muted u-text-sm u-lh-2">
          拖入或点击节点库添加节点<br>
          从节点右侧圆点拖出连线到目标节点左侧圆点<br>
          点击节点选中 → 右侧编辑属性<br>
          点击连线编辑条件 / 删除连线<br>
          滚轮缩放 · 空白处拖拽平移<br>
          <b>Shift + 拖拽</b>：框选多个节点<br>
          <b>Ctrl + 点击</b>：多选 / 取消多选<br>
          <b>Ctrl+C / Ctrl+V</b>：复制 / 粘贴选中节点<br>
          <b>Ctrl+Z / Ctrl+Y</b>：撤销 / 重做（Ctrl+Shift+Z 亦可重做）<br>
          <b>Del / Backspace</b>：删除选中节点或连线<br>
          <b>右键</b>：节点 / 连线 / 画布快捷菜单<br>
          <b>Ctrl+A</b>：全选节点与连线<br>
          顶栏「自动布局」：一键 dagre 排列<br>
          拖动节点结束：靠近的节点自动对齐并显示辅助线<br>
          左下角按钮缩放 / 适应画布
        </div>
      </div>

      <!-- 中：Vue Flow 无限画布 -->
      <div class="canvas-wrap" ref="canvasWrapRef" @dragover.prevent @drop="onCanvasDrop">
        <VueFlow
          v-model:nodes="flowNodes"
          v-model:edges="flowEdges"
          :node-types="nodeTypes"
          :default-edge-options="defaultEdgeOptions"
          :is-valid-connection="isValidConnection"
          :delete-key-code="null"
          :min-zoom="0.2"
          :max-zoom="2"
          :snap-to-grid="true"
          :snap-grid="[20, 20]"
          :connection-radius="28"
          :default-marker-color="markerColor"
          :fit-view-on-init="true"
          :zoom-on-double-click="false"
          :elevate-nodes-on-select="true"
          class="flow-canvas"
          @connect="handleConnect"
          @node-click="onNodeClick"
          @edge-click="onEdgeClick"
          @pane-click="onPaneClick"
          @nodes-delete="onNodesDelete"
          @node-drag-stop="onNodeDragStop"
          @node-context-menu="onNodeContextMenu"
          @edge-context-menu="onEdgeContextMenu"
          @pane-context-menu="onPaneContextMenu"
        >
          <Background :gap="20" :size="1" pattern-color="var(--mfp-color-border-light)" />
          <Controls position="bottom-left" />
          <MiniMap pannable zoomable />
        </VueFlow>
        <!-- 对齐辅助线（画布局部坐标，1 秒后消失） -->
        <div
          v-for="(g, i) in guideLines"
          :key="'guide-' + i"
          class="guide-line"
          :class="g.x !== undefined ? 'guide-v' : 'guide-h'"
          :style="g.x !== undefined ? { left: g.x + 'px' } : { top: g.y + 'px' }"
        ></div>
      </div>

      <!-- 右：属性面板 -->
      <div class="prop-panel" v-if="selected">
        <div class="prop-title">节点属性 · {{ selected.name || selected.key }}</div>
        <el-tabs v-model="ptab">
          <el-tab-pane label="基本" name="basic">
            <el-form label-width="80px" size="small">
              <el-form-item label="节点key">
                <el-input :model-value="selected.key" disabled />
              </el-form-item>
              <el-form-item label="名称"><el-input v-model="selected.name" /></el-form-item>
              <el-form-item label="标签">
                <el-input v-model="selected.tag" placeholder="留空则不展示标签" maxlength="12" show-word-limit />
              </el-form-item>
              <el-form-item label="标签颜色">
                <div class="tag-colors">
                  <span
                    v-for="c in TAG_COLORS"
                    :key="c.value"
                    class="tag-color"
                    :class="{ 'tag-color--active': (selected.tagColor || 'primary') === c.value }"
                    :style="{ background: c.bg, color: c.fg, borderColor: c.border }"
                    :title="c.label"
                    @click="selected.tagColor = c.value"
                  >{{ c.label }}</span>
                </div>
              </el-form-item>
              <el-form-item label="节点说明">
                <el-input
                  v-model="selected.description"
                  type="textarea"
                  :rows="3"
                  maxlength="200"
                  show-word-limit
                  placeholder="流程详情页悬停节点时展示"
                />
              </el-form-item>
              <div class="muted u-text-xs">节点 key 创建后不可修改（作为流程流转标识）。</div>
            </el-form>
          </el-tab-pane>
          <el-tab-pane label="处理人" name="assignee" v-if="selected.type === 'APPROVAL' || selected.type === 'HANDLE'">
            <el-form label-width="80px" size="small">
              <el-form-item label="类型">
                <el-select v-model="selected.assignee.type" class="u-w-full">
                  <el-option label="固定人员" value="FIXED_USER" /><el-option label="表单人员字段" value="FORM_FIELD" />
                  <el-option label="指定角色" value="ROLE" /><el-option label="指定群组" value="GROUP" />
                  <el-option label="条件匹配" value="CONDITION" /><el-option label="发起人本人" value="INITIATOR" />
                </el-select>
              </el-form-item>
              <el-form-item label="值" v-if="!['CONDITION', 'INITIATOR'].includes(selected.assignee.type)">
                <el-input v-model="selected.assignee.value" placeholder="empId / 字段key / 角色编码 / 群组ID" />
              </el-form-item>
              <el-form-item label="条件" v-if="selected.assignee.type === 'CONDITION'">
                <el-input v-model="selected.assignee.expr" placeholder="如 amount > 10000" />
              </el-form-item>
              <el-form-item label="策略">
                <el-select v-model="selected.assignee.policy" class="u-w-full">
                  <el-option label="或签（任一同意）" value="ANY" /><el-option label="会签（全部同意）" value="ALL" /><el-option label="依次逐个审批" value="SEQUENCE" />
                </el-select>
              </el-form-item>
            </el-form>
          </el-tab-pane>
          <el-tab-pane label="表单/按钮" name="form" v-if="selected.type === 'APPROVAL' || selected.type === 'HANDLE'">
            <el-form label-width="80px" size="small">
              <el-form-item label="绑定表单">
                <el-select v-model="selected.formKey" class="u-w-full" clearable>
                  <el-option v-for="f in forms" :key="f.formKey" :label="`${f.name}（${f.formKey}）`" :value="f.formKey" />
                </el-select>
              </el-form-item>
              <el-form-item label="按钮">
                <el-checkbox-group v-model="selected.buttons">
                  <el-checkbox v-for="b in ALL_BUTTONS" :key="b" :value="b" :label="BTN_LABEL[b]" />
                </el-checkbox-group>
              </el-form-item>
              <el-form-item label="超时时限"><el-input-number v-model="selected.timeoutHours" :min="1" /> 小时</el-form-item>
            </el-form>
          </el-tab-pane>
          <el-tab-pane label="消息待办" name="msg" v-if="selected.type === 'APPROVAL' || selected.type === 'HANDLE'">
            <el-form label-width="80px" size="small">
              <el-form-item label="生成待办"><el-switch v-model="selected.todo" :active-value="true" :inactive-value="false" /></el-form-item>
              <el-form-item label="消息模板">
                <el-select v-model="selected.message.template" class="u-w-full" clearable>
                  <el-option label="待办到达 todo_arrive" value="todo_arrive" />
                </el-select>
              </el-form-item>
              <el-form-item label="渠道">
                <el-checkbox-group v-model="selected.message.channels">
                  <el-checkbox value="INBOX" label="站内信" /><el-checkbox value="EMAIL" label="邮件（预留）" />
                </el-checkbox-group>
              </el-form-item>
            </el-form>
          </el-tab-pane>
          <el-tab-pane label="节点层级" name="hierarchy">
            <el-form label-width="80px" size="small">
              <el-form-item label="父节点">
                <el-select v-model="selected.parentKey" clearable placeholder="无（顶层节点）" class="u-w-full">
                  <el-option v-for="n in nodeList.filter(x => x.key !== selected.key)" :key="n.key" :label="`${n.name}（${n.key}）`" :value="n.key" />
                </el-select>
              </el-form-item>
              <el-form-item label="层级">
                <el-input-number v-model="selected.level" :min="0" :max="9" />
              </el-form-item>
              <div class="muted u-text-xs">配置后，该节点在流程详情的节点导航中作为子节点缩进显示；不配置则为顶层。</div>
            </el-form>
          </el-tab-pane>
          <el-tab-pane label="子流程" name="subflow" v-if="selected.type === 'APPROVAL' || selected.type === 'HANDLE'">
            <el-form label-width="80px" size="small">
              <el-form-item label="流程key">
                <el-input v-model="selected.subFlow.procKey" placeholder="被调用流程的 procKey" />
              </el-form-item>
              <el-form-item label="触发条件">
                <el-input v-model="selected.subFlow.condition" placeholder="如 amount > 5000（留空总是创建）" />
              </el-form-item>
              <el-form-item label="模式">
                <el-select v-model="selected.subFlow.mode" class="u-w-full">
                  <el-option label="内接（挂到本节点下）" value="INNER" />
                  <el-option label="外接（独立流程）" value="OUTER" />
                </el-select>
              </el-form-item>
              <div class="muted u-text-xs">该节点【同意】后按条件创建子流程；内接子流程在导航中先显示单号再展开节点。</div>
            </el-form>
          </el-tab-pane>
          <el-tab-pane label="字段权限" name="perm" v-if="selected.type === 'APPROVAL' || selected.type === 'HANDLE'">
            <div class="muted u-mb-1">view/edit：all / related / role:XXX / never（服务端强制执行）</div>
            <div v-for="f in permFields" :key="f.key" class="perm-row">
              <span class="u-w-90px">{{ f.label }}</span>
              <el-select v-model="selected.fieldPerm[f.key].view" size="small" class="u-w-100px">
                <el-option label="所有人" value="all" /><el-option label="相关人" value="related" /><el-option label="不可见" value="never" />
              </el-select>
              <el-select v-model="selected.fieldPerm[f.key].edit" size="small" class="u-w-100px">
                <el-option label="所有人" value="all" /><el-option label="相关人" value="related" /><el-option label="禁止" value="never" />
              </el-select>
            </div>
            <div v-if="!permFields.length" class="muted u-text-xs">当前节点未绑定表单或表单无字段。</div>
          </el-tab-pane>
        </el-tabs>
      </div>
    </div>

    <!-- 右键快捷菜单（固定定位，避免被画布 transform 影响） -->
    <div
      v-if="contextMenu.visible"
      class="ctx-menu"
      :style="{ left: contextMenu.x + 'px', top: contextMenu.y + 'px' }"
      @click.stop
      @contextmenu.prevent
    >
      <template v-if="contextMenu.kind === 'node'">
        <div class="ctx-item" @click="ctxCopyNode">复制节点</div>
        <div class="ctx-item" @click="ctxDeleteNode">删除节点</div>
        <div class="ctx-item" @click="ctxDisconnectNode">断开该节点所有连线</div>
        <div class="ctx-sep"></div>
        <div class="ctx-item" @click="ctxSetKind('START')">设为开始节点</div>
        <div class="ctx-item" @click="ctxSetKind('END')">设为结束节点</div>
      </template>
      <template v-else-if="contextMenu.kind === 'edge'">
        <div class="ctx-item" @click="ctxEditEdge">编辑条件</div>
        <div class="ctx-item" @click="ctxDeleteEdge">删除连线</div>
      </template>
      <template v-else>
        <div class="ctx-item" :class="{ 'ctx-disabled': !clipboard }" @click="pasteClipboard">粘贴（Ctrl+V）</div>
        <div class="ctx-item" @click="autoLayout">自动布局</div>
        <div class="ctx-item" @click="fitCanvas">适应画布</div>
        <div class="ctx-item" @click="selectAll">全选（Ctrl+A）</div>
      </template>
    </div>

    <!-- 连线条件 -->
    <el-dialog v-model="edgeDialog" title="连线条件" width="600">
      <div class="edge-cond-wrap">
        <div class="muted u-text-xs edge-cond-tip">变量 = 表单字段 key；点击插入，或直接输入。字符串值用双引号，如 apply_type == "差旅"。审批动作可用 __action 判断（通过线写 __action == "AGREE"，驳回线写 __action == "REJECT"）</div>
        <el-input
          ref="edgeCondInputRef"
          v-model="edgeCond"
          type="textarea"
          :rows="3"
          placeholder="Aviator 表达式，留空 = 无条件（如 amount > 5000）"
        />
        <div class="var-picker">
          <div class="var-picker-title">可用变量 <span class="muted">（{{ filteredVars.length }} / {{ availableVars.length }}）</span></div>
          <el-input v-model="varSearch" size="small" clearable placeholder="搜索字段 key 或名称" />
          <div class="var-list">
            <div v-for="v in filteredVars" :key="v.key" class="var-item" :title="v.tip" @click="insertVar(v.key)">
              <code class="var-key">{{ v.key }}</code>
              <span class="var-label">{{ v.label }}</span>
              <span class="var-type">{{ v.typeLabel }}</span>
            </div>
            <div v-if="!filteredVars.length" class="var-empty">暂无可用变量，请先在表单设计器中配置字段并绑定表单</div>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="removeEdge()">删除连线</el-button>
        <el-button type="primary" @click="saveEdge">保存</el-button>
      </template>
    </el-dialog>

    <!-- 版本对比 / 流程模拟 / 新手指引（均为只读或临时态，不影响画布数据） -->
    <VersionCompareDialog
      v-model="compareVisible"
      :definition-id="defId"
      :current-content="currentContentJson"
      :current-version="def?.version"
    />
    <FlowSimulatorDialog
      v-model="simVisible"
      :nodes="simNodes"
      :edges="simEdges"
      @highlight="applySimHighlight"
    />
    <DesignerGuideDialog v-model="guideVisible" @confirm="onGuideConfirm" />
  </div>
</template>

<script setup lang="ts">
import AppIcon from '../../components/AppIcon.vue'
import { computed, markRaw, nextTick, onBeforeUnmount, onMounted, ref, unref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { defDetail, defSave, defPublish, defValidate, formList } from '../../api'
import { safeJsonParse } from '../../utils/format'
import { buildFlowSvg, downloadFlowSvg, safeFlowFileName } from '../../utils/flowSvgExport'
import { VueFlow, useVueFlow, MarkerType } from '@vue-flow/core'
import { Background } from '@vue-flow/background'
import { Controls } from '@vue-flow/controls'
import { MiniMap } from '@vue-flow/minimap'
import dagre from 'dagre'
import FlowNode from './FlowNode.vue'
import VersionCompareDialog from './VersionCompareDialog.vue'
import FlowSimulatorDialog from './FlowSimulatorDialog.vue'
import DesignerGuideDialog from './DesignerGuideDialog.vue'

interface SimHighlight {
  activeKey: string | null
  visitedKeys: string[]
  visitedEdgeIds: string[]
}

const route = useRoute()
const defId = computed(() => String(route.params.id || ''))
const def = ref<any>(null)
const flowNodes = ref<any[]>([])
const flowEdges = ref<any[]>([])
const selectedKey = ref<string | null>(null)
const forms = ref<any[]>([])
const ptab = ref('basic')
const saving = ref(false)
const validating = ref(false)
const edgeDialog = ref(false)
const edgeCond = ref('')
const edgeEditingId = ref<string | null>(null)
const canvasWrapRef = ref<HTMLElement | null>(null)
const edgeCondInputRef = ref<any>(null)
const varSearch = ref('')

/* 阶段 3：版本对比 / 模拟运行 / 导出 / 新手指引 */
const GUIDE_STORAGE_KEY = 'mfp-designer-guide-seen'
const compareVisible = ref(false)
const simVisible = ref(false)
const guideVisible = ref(false)
const simNodes = ref<any[]>([])
const simEdges = ref<any[]>([])
const lastSimHighlight = ref<SimHighlight | null>(null)
const currentContentJson = computed(() => buildContent())
const defName = computed(() => String(def.value?.name || '未命名流程'))

const {
  screenToFlowCoordinate, fitView, getSelectedNodes, getSelectedEdges,
  updateNode, updateNodeData
} = useVueFlow()

const nodeTypes = { wf: markRaw(FlowNode) }
const markerColor = 'var(--mfp-color-slate-400)'
const defaultEdgeOptions = {
  type: 'default',
  markerEnd: MarkerType.ArrowClosed,
  selectable: true
}

const ALL_BUTTONS = ['SUBMIT', 'AGREE', 'REJECT', 'RETURN', 'TRANSFER', 'RECALL', 'TERMINATE', 'SAVE', 'URGE']
const BTN_LABEL: Record<string, string> = {
  SUBMIT: '提交', AGREE: '同意', REJECT: '驳回', RETURN: '退回', TRANSFER: '转审',
  RECALL: '撤回', TERMINATE: '撤单', SAVE: '保存', URGE: '催办'
}
const palette = [
  { type: 'APPROVAL', label: '审批节点', color: 'var(--mfp-color-primary)' },
  { type: 'HANDLE', label: '处理节点', color: 'var(--mfp-color-primary)' },
  { type: 'CC', label: '抄送节点', color: 'var(--mfp-color-success)' },
  { type: 'SERVICE', label: '服务节点', color: 'var(--mfp-color-warning)' },
  { type: 'EXCLUSIVE_GATEWAY', label: '排他网关', color: 'var(--mfp-color-warning)' },
  { type: 'PARALLEL_GATEWAY', label: '并行网关', color: 'var(--mfp-color-warning)' }
]
const typeLabel = (t: string) => ({
  START: '开始', END: '结束', APPROVAL: '审批', HANDLE: '处理', CC: '抄送',
  SERVICE: '服务', EXCLUSIVE_GATEWAY: '排他网关', PARALLEL_GATEWAY: '并行网关'
} as any)[t] || t

const statusText = computed(() => ({ DRAFT: '草稿', PUBLISHED: '已发布', OFFLINE: '已下线' } as any)[def.value?.status] || '')

/** 当前选中的节点数据（属性面板直接绑定；多选时显示第一个，避免面板报错） */
const selected = computed<any>(() => {
  if (!selectedKey.value) return null
  return flowNodes.value.find(n => n.id === selectedKey.value)?.data || null
})
const nodeList = computed<any[]>(() => flowNodes.value.map(n => n.data || {}))

const fieldsOf = (formKey: string) => {
  const f = (forms.value || []).find(x => x.formKey === formKey)
  return (safeJsonParse<any>(f?.schemaJson || '{}', {})?.fields || [])
}

/** 字段类型中文标注（展示在可用变量列表中，便于识别字段含义） */
const FIELD_TYPE_LABEL: Record<string, string> = {
  TEXT: '文本', TEXTAREA: '多行文本', AMOUNT: '金额', NUMBER: '数字', DATE: '日期',
  SELECT: '下拉', RADIO: '单选', CHECKBOX: '复选', USER: '人员',
  DEPARTMENT: '部门', ATTACHMENT: '附件'
}

interface AvailableVar {
  key: string
  label: string
  type: string
  typeLabel: string
  formName: string
  tip?: string
}

/** 系统变量：由引擎在推进时注入，不来自表单 schema（固定置顶，带明显标识） */
const SYSTEM_VARS: AvailableVar[] = [{
  key: '__action',
  label: '审批动作（同意/驳回）',
  type: 'SYSTEM',
  typeLabel: '系统变量',
  formName: '系统变量',
  tip: '通过分支写 __action == "AGREE"；驳回分支写 __action == "REJECT"'
}]

/**
 * 与 fieldsOf 独立：变量选择器优先取流程绑定的已发布版本，其次取任意已发布版本，
 * 避免草稿版本字段影响条件配置（同一 formKey 可能存在多个版本）。
 */
const preferredFormOf = (formKey: string, boundFormId?: any) => {
  const candidates = (forms.value || []).filter(x => x.formKey === formKey)
  const bound = boundFormId !== undefined && boundFormId !== null
    ? candidates.find(x => String(x.id) === String(boundFormId) && x.status === 'PUBLISHED')
    : undefined
  return bound || candidates.find(x => x.status === 'PUBLISHED') || candidates[0]
}
const publishedFieldsOf = (formKey: string, boundFormId?: any): any[] => {
  const form = preferredFormOf(formKey, boundFormId)
  return safeJsonParse<any>(form?.schemaJson || '{}', {})?.fields || []
}

/**
 * 连线条件可用的变量：主表单 + 各节点绑定表单的字段 key 并集（按 key 去重）。
 * 主表单按 def.formId 与 forms 中的 id 匹配得到 formKey。
 */
const availableVars = computed<AvailableVar[]>(() => {
  const formKeys: string[] = []
  const mainForm = (forms.value || []).find(x => String(x.id) === String(def.value?.formId))
  if (mainForm?.formKey) formKeys.push(mainForm.formKey)
  for (const node of nodeList.value) {
    if (node?.formKey && !formKeys.includes(node.formKey)) formKeys.push(node.formKey)
  }

  const result: AvailableVar[] = [...SYSTEM_VARS]
  const seenKeys = new Set<string>(SYSTEM_VARS.map(v => v.key))
  for (const formKey of formKeys) {
    // 流程主表单按 def.formId 绑定了具体版本，变量应取自该已发布版本
    const boundFormId = mainForm?.formKey === formKey ? mainForm.id : undefined
    const form = preferredFormOf(formKey, boundFormId)
    for (const field of publishedFieldsOf(formKey, boundFormId)) {
      const key = String(field?.key || '').trim()
      if (!key || seenKeys.has(key)) continue
      seenKeys.add(key)
      const type = String(field?.type || '')
      result.push({
        key,
        label: String(field?.label || key),
        type,
        typeLabel: FIELD_TYPE_LABEL[type] || type || '字段',
        formName: String(form?.name || formKey)
      })
    }
  }
  return result
})

/** 按 key / 名称 / 所属表单过滤变量列表 */
const filteredVars = computed<AvailableVar[]>(() => {
  const kw = varSearch.value.trim().toLowerCase()
  if (!kw) return availableVars.value
  return availableVars.value.filter(v =>
    v.key.toLowerCase().includes(kw) ||
    v.label.toLowerCase().includes(kw) ||
    v.formName.toLowerCase().includes(kw)
  )
})

/** 把字段 key 插入到表达式输入框的光标位置，并把光标移到插入内容之后 */
const insertVar = async (key: string) => {
  const wrapper = edgeCondInputRef.value?.$el
  const textarea = (wrapper?.querySelector?.('textarea') || wrapper) as HTMLTextAreaElement | null
  const text = edgeCond.value || ''
  let start = text.length
  let end = text.length
  if (textarea && typeof textarea.selectionStart === 'number' && typeof textarea.selectionEnd === 'number') {
    start = textarea.selectionStart
    end = textarea.selectionEnd
  }
  edgeCond.value = text.slice(0, start) + key + text.slice(end)
  await nextTick()
  const caret = start + key.length
  if (textarea) {
    textarea.focus()
    textarea.setSelectionRange(caret, caret)
  }
}

/** 为节点补齐字段权限默认值（只在数据加载 / 绑定表单等真实变更时调用，不在渲染期写数据） */
const ensureFieldPerm = (data: any) => {
  if (!data) return
  if (!data.fieldPerm || typeof data.fieldPerm !== 'object') data.fieldPerm = {}
  for (const f of fieldsOf(data.formKey)) {
    if (!data.fieldPerm[f.key]) data.fieldPerm[f.key] = { view: 'all', edit: 'all' }
  }
}
/** 字段权限面板：只读，返回当前表单字段列表（默认值由 ensureFieldPerm 补齐） */
const permFields = computed<any[]>(() => {
  const sel = selected.value
  return sel ? fieldsOf(sel.formKey) : []
})
/** 仅当同一节点的表单绑定发生变化时补齐权限项；单纯切换选中节点不产生历史记录 */
let lastPermNodeKey: string | null = null
let lastPermFormKey: string | undefined = undefined
watch(() => ({ key: selected.value?.key, formKey: selected.value?.formKey }), ({ key, formKey }) => {
  if (key && key === lastPermNodeKey && formKey !== lastPermFormKey) {
    ensureFieldPerm(selected.value)
  }
  lastPermNodeKey = key || null
  lastPermFormKey = formKey
}, { flush: 'post' })

/* ---------------- 撤销 / 重做（快照栈 + 300ms 防抖 watch） ---------------- */
interface HistorySnapshot {
  nodes: any[]
  edges: any[]
  selectedKey: string | null
}

const HISTORY_LIMIT = 50
const undoStack = ref<HistorySnapshot[]>([])
const redoStack = ref<HistorySnapshot[]>([])
let suppressHistory = false
let historyTimer: ReturnType<typeof setTimeout> | null = null
let lastFingerprint = ''
let lastCommitted: HistorySnapshot = { nodes: [], edges: [], selectedKey: null }

/** 纯 JSON 数据深拷贝，避免快照与原图共享引用 */
const deepClone = <T,>(value: T): T => JSON.parse(JSON.stringify(value)) as T

/**
 * 剔除运行时临时字段（下划线开头，如 __simActive），
 * 确保模拟高亮既不进入撤销历史，也不写入持久化 content。
 */
const stripRuntimeFields = (value: any): any => {
  if (Array.isArray(value)) return value.map(stripRuntimeFields)
  if (value && typeof value === 'object' && !(value instanceof Date)) {
    const copy: any = {}
    for (const key of Object.keys(value)) {
      if (key.startsWith('_')) continue
      copy[key] = stripRuntimeFields(value[key])
    }
    return copy
  }
  return value
}

/** 快照只保留恢复所需字段，剔除 Vue Flow 的临时渲染字段 */
const normalizeNode = (n: any) => ({
  id: n.id,
  type: n.type || 'wf',
  position: { x: Math.round(n.position?.x ?? 0), y: Math.round(n.position?.y ?? 0) },
  data: stripRuntimeFields(deepClone(n.data || {})),
  deletable: n.deletable !== false,
  selected: !!n.selected
})
const normalizeEdge = (e: any) => ({
  id: e.id,
  source: e.source,
  target: e.target,
  ...(e.sourceHandle !== undefined ? { sourceHandle: e.sourceHandle } : {}),
  ...(e.targetHandle !== undefined ? { targetHandle: e.targetHandle } : {}),
  label: e.label,
  markerEnd: e.markerEnd,
  data: deepClone(e.data || {}),
  selected: !!e.selected
})
const takeSnapshot = (): HistorySnapshot => ({
  nodes: flowNodes.value.map(normalizeNode),
  edges: flowEdges.value.map(normalizeEdge),
  selectedKey: selectedKey.value
})
/**
 * 历史指纹：只覆盖会改变流程语义的内容（结构 / 位置 / 节点数据 / 连线数据）。
 * 选中态不计入指纹，避免单纯点击节点产生撤销记录。
 * JSON.stringify 在 watch getter 内执行，以保证嵌套 data 字段的变更可被追踪。
 */
const fingerprint = (): string => JSON.stringify({
  nodes: flowNodes.value.map(n => ({
    id: n.id,
    type: n.type,
    position: { x: Math.round(n.position?.x ?? 0), y: Math.round(n.position?.y ?? 0) },
    data: stripRuntimeFields(n.data || {})
  })),
  edges: flowEdges.value.map(e => ({ id: e.id, source: e.source, target: e.target, label: e.label, data: e.data }))
})

/** 将自上次提交以来的所有变更合并为一条历史记录（记录变更前状态） */
const commitHistory = () => {
  if (historyTimer) {
    clearTimeout(historyTimer)
    historyTimer = null
  }
  if (suppressHistory) return
  const fp = fingerprint()
  if (fp === lastFingerprint) return
  undoStack.value = [...undoStack.value, deepClone(lastCommitted)].slice(-HISTORY_LIMIT)
  redoStack.value = []
  lastCommitted = takeSnapshot()
  lastFingerprint = fp
}

watch(fingerprint, () => {
  if (suppressHistory) return
  if (historyTimer) clearTimeout(historyTimer)
  historyTimer = setTimeout(commitHistory, 300)
}, { flush: 'post' })

const applySnapshot = (snap: HistorySnapshot) => {
  flowNodes.value = snap.nodes.map(normalizeNode)
  flowEdges.value = snap.edges.map(normalizeEdge)
  selectedKey.value = snap.selectedKey
  // 撤销/重做恢复快照会剔除临时字段，模拟中需立即恢复画布高亮
  if (simVisible.value && lastSimHighlight.value) applySimHighlight(lastSimHighlight.value)
}
/** 同步历史基线：撤销/重做与初始化后调用，避免把程序化恢复当作新操作 */
const syncHistoryBaseline = async () => {
  await nextTick()
  lastCommitted = takeSnapshot()
  lastFingerprint = fingerprint()
  suppressHistory = false
}

const undo = () => {
  commitHistory()
  if (!undoStack.value.length) return
  const snap = undoStack.value[undoStack.value.length - 1]
  redoStack.value = [...redoStack.value, takeSnapshot()].slice(-HISTORY_LIMIT)
  undoStack.value = undoStack.value.slice(0, -1)
  suppressHistory = true
  applySnapshot(snap)
  lastCommitted = deepClone(snap)
  void syncHistoryBaseline()
}
const redo = () => {
  commitHistory()
  if (!redoStack.value.length) return
  const snap = redoStack.value[redoStack.value.length - 1]
  undoStack.value = [...undoStack.value, takeSnapshot()].slice(-HISTORY_LIMIT)
  redoStack.value = redoStack.value.slice(0, -1)
  suppressHistory = true
  applySnapshot(snap)
  lastCommitted = deepClone(snap)
  void syncHistoryBaseline()
}

/* ---------------- 节点 / 连线模型 ---------------- */
/** 标签预设色：仅引用语义 token，保证暗色主题下可读 */
const TAG_COLORS = [
  { value: 'primary', label: '蓝', bg: 'var(--mfp-color-primary-bg)', fg: 'var(--mfp-color-primary)', border: 'var(--mfp-color-primary-border)' },
  { value: 'success', label: '绿', bg: 'var(--mfp-color-success-bg)', fg: 'var(--mfp-color-success)', border: 'var(--mfp-color-success-border)' },
  { value: 'warning', label: '橙', bg: 'var(--mfp-color-warning-bg)', fg: 'var(--mfp-color-warning)', border: 'var(--mfp-color-warning-border)' },
  { value: 'danger', label: '红', bg: 'var(--mfp-color-danger-bg)', fg: 'var(--mfp-color-danger)', border: 'var(--mfp-color-danger-border)' },
  { value: 'info', label: '灰', bg: 'var(--mfp-color-info-bg)', fg: 'var(--mfp-color-info)', border: 'var(--mfp-color-info-border)' }
]
const edgeLabel = (from: string, to: string, condition?: string | null) => condition || `${from} → ${to}`
const makeEdge = (from: string, to: string, condition = '') => ({
  id: `${from}->${to}`,
  source: from,
  target: to,
  label: edgeLabel(from, to, condition),
  markerEnd: MarkerType.ArrowClosed,
  data: { condition }
})

const newKey = (type: string) => type.toLowerCase() + '_' + Math.random().toString(36).slice(2, 6)
const newNodeData = (type: string, name: string, key: string) => {
  const data: any = { key, type, name, tag: '', tagColor: 'primary', description: '' }
  if (type === 'APPROVAL' || type === 'HANDLE') {
    data.assignee = { type: 'ROLE', value: '', policy: 'ANY' }
    data.buttons = ['AGREE', 'REJECT', 'SAVE']
    data.todo = true
    data.message = { template: 'todo_arrive', channels: ['INBOX'] }
    data.fieldPerm = {}
    data.subFlow = { procKey: '', condition: '', mode: 'INNER' }
  }
  return data
}

/* ---------------- 节点库拖拽 / 点击添加 ---------------- */
const onPaletteDragStart = (ev: DragEvent, p: any) => {
  ev.dataTransfer?.setData('application/mfp-node', p.type)
  if (ev.dataTransfer) ev.dataTransfer.effectAllowed = 'copy'
}

const addNode = (p: any, pos?: { x: number; y: number }) => {
  const key = newKey(p.type)
  const data = newNodeData(p.type, p.label, key)
  ensureFieldPerm(data)
  let position = pos
  if (!position) {
    const rect = canvasWrapRef.value?.getBoundingClientRect()
    const cx = rect ? rect.left + rect.width / 2 : 400
    const cy = rect ? rect.top + rect.height / 2 : 300
    const flowPos = screenToFlowCoordinate({ x: cx, y: cy })
    const offset = (flowNodes.value.length % 6) * 24
    position = { x: flowPos.x - 84 + offset, y: flowPos.y - 30 + offset }
  }
  flowNodes.value = [
    ...flowNodes.value.map(n => ({ ...n, selected: false })),
    {
      id: key,
      type: 'wf',
      position: { x: Math.round(position.x), y: Math.round(position.y) },
      data,
      deletable: p.type !== 'START' && p.type !== 'END',
      selected: true
    }
  ]
  selectedKey.value = key
}

const onCanvasDrop = (ev: DragEvent) => {
  ev.preventDefault()
  const type = ev.dataTransfer?.getData('application/mfp-node')
  const p = palette.find(x => x.type === type)
  if (!p) return
  const flowPos = screenToFlowCoordinate({ x: ev.clientX, y: ev.clientY })
  addNode(p, { x: flowPos.x - 84, y: flowPos.y - 30 })
}

/* ---------------- 连线 ---------------- */
const isValidConnection = (conn: any) => {
  const s = conn?.source
  const t = conn?.target
  // 仅做基本校验：source/target 必须存在且不同。
  // 不要在加载已有边时按 source/target 查重——Vue Flow 初始化已有边时也会调用本函数，
  // 查重会把已存在的边全部判定为无效并丢弃（导致连线不显示）。
  // 重复连线的拦截交给 handleConnect 与 Vue Flow 自身的 connectionExists 机制。
  return !!s && !!t && s !== t
}

const handleConnect = (connection: any) => {
  const source = connection?.source
  const target = connection?.target
  if (!source || !target) return
  if (source === target) {
    ElMessage.warning('不能连接节点自身')
    return
  }
  if (flowEdges.value.some(e => e.source === source && e.target === target)) {
    ElMessage.warning(`连线 ${source} → ${target} 已存在`)
    return
  }
  flowEdges.value = [...flowEdges.value, { ...makeEdge(source, target), selected: false }]
  ElMessage.success(`已建立连线：${source} → ${target}`)
}

/* ---------------- 选中 / 弹窗 ---------------- */
const onNodeClick = (payload: any) => {
  const node = payload?.node
  const selectedNodes = (unref(getSelectedNodes) || []) as any[]
  if (selectedNodes.length > 1) {
    selectedKey.value = selectedNodes[0].id
    return
  }
  if (node) selectedKey.value = node.id
}

const onEdgeClick = (payload: any) => {
  const edge = payload?.edge
  if (edge) editEdge(edge)
}

const onPaneClick = () => {
  selectedKey.value = null
}

const onNodesDelete = (deleted: any[]) => {
  const ids = (deleted || []).map(n => n.id)
  if (selectedKey.value && ids.includes(selectedKey.value)) selectedKey.value = null
}

const editEdge = (e: any) => {
  edgeEditingId.value = e.id
  edgeCond.value = e.data?.condition || ''
  varSearch.value = ''
  edgeDialog.value = true
}
const saveEdge = () => {
  const id = edgeEditingId.value
  if (!id) return
  const condition = edgeCond.value.trim()
  flowEdges.value = flowEdges.value.map(e => e.id === id
    ? { ...e, label: edgeLabel(e.source, e.target, condition), data: { ...(e.data || {}), condition } }
    : e)
  edgeDialog.value = false
}
const removeEdge = () => {
  const id = edgeEditingId.value
  if (id) flowEdges.value = flowEdges.value.filter(e => e.id !== id)
  edgeDialog.value = false
}

/* ---------------- 对齐辅助线 + 拖拽结束吸附 ---------------- */
const guideLines = ref<{ x?: number; y?: number }[]>([])
let guideTimer: ReturnType<typeof setTimeout> | null = null

const onNodeDragStop = (payload: any) => {
  const id = payload?.node?.id
  if (!id) return
  const node = flowNodes.value.find(n => n.id === id)
  if (!node) return
  const px = Math.round(node.position?.x ?? 0)
  const py = Math.round(node.position?.y ?? 0)
  let nx = px
  let ny = py
  let alignedX: string | null = null
  let alignedY: string | null = null
  for (const other of flowNodes.value) {
    if (other.id === id) continue
    const ox = Math.round(other.position?.x ?? 0)
    const oy = Math.round(other.position?.y ?? 0)
    if (!alignedX && Math.abs(px - ox) <= 8) {
      nx = ox
      alignedX = other.id
    }
    if (!alignedY && Math.abs(py - oy) <= 8) {
      ny = oy
      alignedY = other.id
    }
    if (alignedX && alignedY) break
  }
  if (nx !== px || ny !== py) {
    flowNodes.value = flowNodes.value.map(n => n.id === id ? { ...n, position: { x: nx, y: ny } } : n)
  }
  // 把拖拽及吸附合并为一条历史记录（拖拽中的连续 position 变更由 300ms 防抖合并）
  commitHistory()
  if (!alignedX && !alignedY) return
  void nextTick(() => {
    const wrap = canvasWrapRef.value?.getBoundingClientRect()
    const el = document.querySelector(`.vue-flow__node[data-id="${id}"]`) as HTMLElement | null
    if (!wrap || !el) return
    const rect = el.getBoundingClientRect()
    const lines: { x?: number; y?: number }[] = []
    if (alignedX) lines.push({ x: rect.left - wrap.left + rect.width / 2 })
    if (alignedY) lines.push({ y: rect.top - wrap.top + rect.height / 2 })
    guideLines.value = lines
    if (guideTimer) clearTimeout(guideTimer)
    guideTimer = setTimeout(() => { guideLines.value = [] }, 1000)
  })
}

/* ---------------- 复制 / 粘贴 / 全选 ---------------- */
interface ClipboardData { nodes: any[]; edges: any[] }
const clipboard = ref<ClipboardData | null>(null)

const copyNodes = (ids: string[]) => {
  const idSet = new Set(ids)
  const nodes = flowNodes.value.filter(n => idSet.has(n.id)).map(normalizeNode)
  if (!nodes.length) {
    ElMessage.warning('请先选择要复制的节点')
    return
  }
  const edges = flowEdges.value
    .filter(e => idSet.has(e.source) && idSet.has(e.target))
    .map(normalizeEdge)
  clipboard.value = { nodes, edges }
  ElMessage.success(`已复制 ${nodes.length} 个节点`)
  hideContextMenu()
}
const copySelection = () => {
  const ids = ((unref(getSelectedNodes) || []) as any[]).map(n => n.id as string)
  copyNodes(ids.length ? ids : (selectedKey.value ? [selectedKey.value] : []))
}

const pasteClipboard = () => {
  const data = clipboard.value
  if (!data || !data.nodes.length) {
    ElMessage.warning('剪贴板为空，请先复制节点')
    return
  }
  const idMap = new Map<string, string>()
  const newNodes = data.nodes.map(n => {
    const key = newKey(n.data?.type || 'APPROVAL')
    idMap.set(n.id, key)
    return normalizeNode({
      ...n,
      id: key,
      selected: true,
      position: { x: n.position.x + 40, y: n.position.y + 40 },
      data: { ...deepClone(n.data || {}), key, name: `${n.data?.name || n.id} 副本` }
    })
  })
  const newEdges = data.edges
    .map(e => makeEdge(idMap.get(e.source) || '', idMap.get(e.target) || '', e.data?.condition || ''))
    .filter(e => e.source && e.target)
  flowNodes.value = [
    ...flowNodes.value.map(n => ({ ...n, selected: false })),
    ...newNodes
  ]
  flowEdges.value = [
    ...flowEdges.value.map(e => ({ ...e, selected: false })),
    ...newEdges.map(e => ({ ...e, selected: false }))
  ]
  selectedKey.value = newNodes[0]?.id || null
  ElMessage.success(`已粘贴 ${newNodes.length} 个节点`)
  hideContextMenu()
}

const selectAll = () => {
  flowNodes.value = flowNodes.value.map(n => ({ ...n, selected: true }))
  flowEdges.value = flowEdges.value.map(e => ({ ...e, selected: true }))
  selectedKey.value = flowNodes.value[0]?.id || null
  hideContextMenu()
}

/* ---------------- 删除 ---------------- */
const deleteNodeById = (key: string) => {
  const node = flowNodes.value.find(n => n.id === key)
  if (!node) return false
  if (node.data?.type === 'START' || node.data?.type === 'END') {
    ElMessage.warning('开始/结束节点不可删除')
    return false
  }
  flowNodes.value = flowNodes.value.filter(n => n.id !== key)
  flowEdges.value = flowEdges.value.filter(e => e.source !== key && e.target !== key)
  if (selectedKey.value === key) selectedKey.value = null
  return true
}

const deleteSelection = () => {
  const selectedNodes = (unref(getSelectedNodes) || []) as any[]
  if (selectedNodes.length > 1) {
    const removable = selectedNodes.filter(n => n.data?.type !== 'START' && n.data?.type !== 'END')
    if (!removable.length) {
      ElMessage.warning('开始/结束节点不可删除')
      return
    }
    const ids = new Set(removable.map(n => n.id as string))
    flowNodes.value = flowNodes.value.filter(n => !ids.has(n.id))
    flowEdges.value = flowEdges.value.filter(e => !ids.has(e.source) && !ids.has(e.target))
    selectedKey.value = null
    const skipped = selectedNodes.length - removable.length
    ElMessage.success(`已删除 ${removable.length} 个节点${skipped ? `，跳过 ${skipped} 个开始/结束节点` : ''}`)
    return
  }
  const key = selectedNodes.length === 1 ? selectedNodes[0].id : selectedKey.value
  if (key) {
    deleteNodeById(key)
    return
  }
  const selectedEdges = (unref(getSelectedEdges) || []) as any[]
  if (selectedEdges.length) {
    const ids = new Set(selectedEdges.map(e => e.id as string))
    flowEdges.value = flowEdges.value.filter(e => !ids.has(e.id))
    ElMessage.success(`已删除 ${selectedEdges.length} 条连线`)
  }
}

/** Del / Backspace 删除，Ctrl+C/V/Z/Y/A 快捷键（输入态不拦截） */
const isTypingTarget = (target: EventTarget | null) => {
  const el = target as HTMLElement | null
  const tag = el?.tagName?.toLowerCase() || ''
  return tag === 'input' || tag === 'textarea' || tag === 'select' || !!el?.isContentEditable
}
const onKeydown = (ev: KeyboardEvent) => {
  hideContextMenu()
  const ctrlOrMeta = ev.ctrlKey || ev.metaKey
  const key = ev.key.toLowerCase()
  if (ctrlOrMeta && key === 'z') {
    if (isTypingTarget(ev.target)) return
    ev.preventDefault()
    if (ev.shiftKey) redo()
    else undo()
    return
  }
  if (ctrlOrMeta && key === 'y') {
    if (isTypingTarget(ev.target)) return
    ev.preventDefault()
    redo()
    return
  }
  if (ctrlOrMeta && key === 'c') {
    if (isTypingTarget(ev.target)) return
    ev.preventDefault()
    copySelection()
    return
  }
  if (ctrlOrMeta && key === 'v') {
    if (isTypingTarget(ev.target)) return
    ev.preventDefault()
    pasteClipboard()
    return
  }
  if (ctrlOrMeta && key === 'a') {
    if (isTypingTarget(ev.target)) return
    ev.preventDefault()
    selectAll()
    return
  }
  if (ev.key === 'Delete' || ev.key === 'Backspace') {
    if (isTypingTarget(ev.target) || edgeDialog.value) return
    ev.preventDefault()
    deleteSelection()
  }
}

/* ---------------- 一键自动布局（dagre） ---------------- */
const autoLayout = () => {
  if (!flowNodes.value.length) {
    ElMessage.warning('画布为空，无需布局')
    return
  }
  const graph = new dagre.graphlib.Graph()
  graph.setGraph({ rankdir: 'LR', nodesep: 60, ranksep: 100 })
  graph.setDefaultEdgeLabel(() => ({}))
  const ids = new Set(flowNodes.value.map(n => n.id as string))
  flowNodes.value.forEach(n => graph.setNode(n.id, { width: 168, height: 60 }))
  flowEdges.value.forEach(e => {
    if (ids.has(e.source) && ids.has(e.target)) graph.setEdge(e.source, e.target)
  })
  dagre.layout(graph)
  flowNodes.value = flowNodes.value.map(n => {
    const placed = graph.node(n.id)
    if (!placed) return n
    return { ...n, position: { x: Math.round(placed.x - 84), y: Math.round(placed.y - 30) } }
  })
  void nextTick(() => fitView({ padding: 0.2 }))
  ElMessage.success('已完成自动布局')
  hideContextMenu()
}

/* ---------------- 右键菜单 ---------------- */
interface ContextMenuState {
  visible: boolean
  x: number
  y: number
  kind: 'node' | 'edge' | 'pane'
  id: string | null
}
const contextMenu = ref<ContextMenuState>({ visible: false, x: 0, y: 0, kind: 'pane', id: null })

const showContextMenu = (kind: ContextMenuState['kind'], id: string | null, event?: MouseEvent) => {
  if (!event) return
  event.preventDefault()
  contextMenu.value = {
    visible: true,
    x: Math.max(0, Math.min(event.clientX, window.innerWidth - 180)),
    y: Math.max(0, Math.min(event.clientY, window.innerHeight - 240)),
    kind,
    id
  }
}
const hideContextMenu = () => { contextMenu.value.visible = false }

const onNodeContextMenu = (payload: any) => {
  showContextMenu('node', payload?.node?.id || null, payload?.event)
}
const onEdgeContextMenu = (payload: any) => {
  showContextMenu('edge', payload?.edge?.id || null, payload?.event)
}
const onPaneContextMenu = (payload: any) => {
  showContextMenu('pane', null, payload?.event)
}

const ctxCopyNode = () => {
  if (contextMenu.value.id) copyNodes([contextMenu.value.id])
}
const ctxDeleteNode = () => {
  const id = contextMenu.value.id
  hideContextMenu()
  if (id) {
    if (deleteNodeById(id)) ElMessage.success('节点已删除')
  }
}
const ctxDisconnectNode = () => {
  const id = contextMenu.value.id
  hideContextMenu()
  if (!id) return
  const before = flowEdges.value.length
  flowEdges.value = flowEdges.value.filter(e => e.source !== id && e.target !== id)
  const removed = before - flowEdges.value.length
  ElMessage.success(removed ? `已断开 ${removed} 条连线` : '该节点没有连线')
}
const ctxSetKind = (type: 'START' | 'END') => {
  const id = contextMenu.value.id
  hideContextMenu()
  if (!id) return
  if (flowNodes.value.some(n => n.data?.type === type)) {
    ElMessage.warning(`已有${typeLabel(type)}节点，请先删除`)
    return
  }
  flowNodes.value = flowNodes.value.map(n => n.id === id
    ? { ...n, deletable: false, data: { ...n.data, type } }
    : n)
  ElMessage.success(`已设为${typeLabel(type)}节点`)
}
const ctxEditEdge = () => {
  const id = contextMenu.value.id
  hideContextMenu()
  const edge = flowEdges.value.find(e => e.id === id)
  if (edge) editEdge(edge)
}
const ctxDeleteEdge = () => {
  const id = contextMenu.value.id
  hideContextMenu()
  if (id) {
    flowEdges.value = flowEdges.value.filter(e => e.id !== id)
    ElMessage.success('连线已删除')
  }
}

/* ---------------- 保存 / 校验 / 发布 ---------------- */
const buildContent = () => JSON.stringify({
  nodes: flowNodes.value.map((n: any) => {
    const d = stripRuntimeFields(n.data || {})
    return {
      ...d,
      x: Math.round(n.position?.x ?? 0),
      y: Math.round(n.position?.y ?? 0),
      assignee: (d.type === 'APPROVAL' || d.type === 'HANDLE' || d.type === 'CC') ? d.assignee : undefined,
      buttons: (d.type === 'APPROVAL' || d.type === 'HANDLE') ? d.buttons : undefined,
      message: (d.type === 'APPROVAL' || d.type === 'HANDLE') ? d.message : undefined,
      fieldPerm: (d.type === 'APPROVAL' || d.type === 'HANDLE') ? d.fieldPerm : undefined
    }
  }),
  flows: flowEdges.value.map((e: any) => ({
    from: e.source,
    to: e.target,
    condition: e.data?.condition || null
  }))
})

const contentToCanvas = (content: string) => {
  const model = safeJsonParse<any>(content, {})
  const xs = [120, 340, 560, 780, 1000]
  flowNodes.value = (model.nodes || []).map((n: any, i: number) => {
    const data: any = {
      ...n,
      tag: n.tag || '',
      tagColor: n.tagColor || 'primary',
      description: n.description || '',
      assignee: n.assignee || (n.type === 'APPROVAL' || n.type === 'HANDLE' ? { type: 'ROLE', value: '', policy: 'ANY' } : undefined),
      buttons: n.buttons || (n.type === 'APPROVAL' || n.type === 'HANDLE' ? ['AGREE', 'REJECT'] : undefined),
      message: n.message || (n.type === 'APPROVAL' || n.type === 'HANDLE' ? { template: 'todo_arrive', channels: ['INBOX'] } : undefined),
      fieldPerm: n.fieldPerm || (n.type === 'APPROVAL' || n.type === 'HANDLE' ? {} : undefined),
      subFlow: n.subFlow || (n.type === 'APPROVAL' || n.type === 'HANDLE' ? { procKey: '', condition: '', mode: 'INNER' } : undefined)
    }
    delete data.x
    delete data.y
    ensureFieldPerm(data)
    return {
      id: n.key,
      type: 'wf',
      position: { x: n.x ?? xs[i % xs.length], y: n.y ?? (120 + (i % 3) * 140) },
      data,
      deletable: n.type !== 'START' && n.type !== 'END',
      selected: false
    }
  })
  flowEdges.value = (model.flows || []).map((f: any) => ({ ...makeEdge(f.from, f.to, f.condition || ''), selected: false }))
}

const fitCanvas = () => {
  fitView({ padding: 0.2 })
  hideContextMenu()
}

/* ---------------- 版本对比 / 模拟运行 / 导出 SVG / 操作指引 ---------------- */
/** 模拟前对当前画布做只读快照，避免推演过程中编辑影响路径判定 */
const openSimulator = () => {
  simNodes.value = flowNodes.value.map((n: any) => ({
    key: String(n.data?.key || n.id || ''),
    type: String(n.data?.type || ''),
    name: String(n.data?.name || n.data?.key || n.id || '')
  }))
  simEdges.value = flowEdges.value.map((e: any) => ({
    id: String(e.id || `${e.source}->${e.target}`),
    source: String(e.source || ''),
    target: String(e.target || ''),
    label: String(e.label || ''),
    condition: String(e.data?.condition || '')
  }))
  simVisible.value = true
}

/** 只保留非模拟高亮的 class，避免清除时误删用户自定义 class */
const withoutSimClasses = (cls: string): string => String(cls || '')
  .split(/\s+/)
  .filter(c => c && c !== 'sim-active' && c !== 'sim-visited')
  .join(' ')

/**
 * 将模拟状态映射到画布。
 * - data.__simActive / __simVisited 供 FlowNode 内部 div 使用；通过官方 updateNodeData 同步到 Vue Flow 内部 store，
 *   避免整体替换 v-model 数组时内部节点复用旧 data 引用导致 FlowNode props 不刷新。
 * - node.class 由 Vue Flow 直接渲染到 .vue-flow__node 包装节点，保证画布高亮 class 可见。
 * 两类字段均被 stripRuntimeFields / normalizeNode 过滤，不进入历史与持久化。
 */
const applySimHighlight = (h: SimHighlight) => {
  lastSimHighlight.value = h
  const visited = new Set(h.visitedKeys || [])
  const visitedEdges = new Set(h.visitedEdgeIds || [])
  flowNodes.value = flowNodes.value.map((n: any) => {
    const active = n.id === h.activeKey
    const passed = visited.has(n.id)
    const data = n.data || {}
    const cls = [withoutSimClasses(n.class), active ? 'sim-active' : '', passed ? 'sim-visited' : '']
      .filter(Boolean).join(' ')
    if (!!data.__simActive === active && !!data.__simVisited === passed && (n.class || '') === cls) return n
    return { ...n, class: cls, data: { ...data, __simActive: active, __simVisited: passed } }
  })
  // 显式刷新内部 store 的节点 data 与 class，确保 FlowNode / 包装节点立即收到新 props
  flowNodes.value.forEach((n: any) => {
    updateNodeData(n.id, { __simActive: !!n.data?.__simActive, __simVisited: !!n.data?.__simVisited })
    updateNode(n.id, { class: n.class || '' })
  })
  flowEdges.value = flowEdges.value.map((e: any) => {
    const cls = visitedEdges.has(e.id) ? 'sim-edge-visited' : ''
    if ((e.class || '') === cls) return e
    return { ...e, class: cls }
  })
}
const clearSimHighlight = () => {
  if (flowNodes.value.some((n: any) => n.data?.__simActive || n.data?.__simVisited || n.class)) {
    flowNodes.value = flowNodes.value.map((n: any) => {
      const data = n.data || {}
      const cls = withoutSimClasses(n.class)
      if (!data.__simActive && !data.__simVisited && cls === (n.class || '')) return n
      const next = { ...data }
      delete next.__simActive
      delete next.__simVisited
      return { ...n, class: cls, data: next }
    })
    flowNodes.value.forEach((n: any) => {
      updateNodeData(n.id, { __simActive: false, __simVisited: false })
      updateNode(n.id, { class: n.class || '' })
    })
  }
  if (flowEdges.value.some((e: any) => e.class === 'sim-edge-visited')) {
    flowEdges.value = flowEdges.value.map((e: any) => e.class === 'sim-edge-visited' ? { ...e, class: '' } : e)
  }
}
watch(simVisible, (visible: boolean) => {
  if (!visible) {
    clearSimHighlight()
    lastSimHighlight.value = null
  }
})

/** 导出 SVG：颜色在工具函数中从 token 读取，不落库、不新增依赖 */
const exportSvg = () => {
  if (!flowNodes.value.length) {
    ElMessage.warning('画布为空，暂无可导出的内容')
    return
  }
  try {
    const nodes = flowNodes.value.map((n: any) => ({
      key: String(n.data?.key || n.id || ''),
      type: String(n.data?.type || ''),
      name: String(n.data?.name || n.data?.key || n.id || ''),
      x: Number(n.position?.x ?? 0),
      y: Number(n.position?.y ?? 0),
      parentKey: n.data?.parentKey || null,
      level: n.data?.level,
      subFlow: n.data?.subFlow || null
    }))
    const edges = flowEdges.value.map((e: any) => ({
      from: String(e.source || ''),
      to: String(e.target || ''),
      condition: e.data?.condition || null,
      label: e.label || null
    }))
    const svg = buildFlowSvg(nodes, edges, defName.value)
    downloadFlowSvg(svg, safeFlowFileName(defName.value, def.value?.version))
    ElMessage.success('SVG 已导出')
  } catch (error: any) {
    ElMessage.error(`导出 SVG 失败：${error?.message || error}`)
  }
}

const onGuideConfirm = (dontShow: boolean) => {
  if (dontShow) localStorage.setItem(GUIDE_STORAGE_KEY, '1')
  else localStorage.removeItem(GUIDE_STORAGE_KEY)
}

const doSave = async () => {
  saving.value = true
  try {
    await defSave(route.params.id as any, { content: buildContent() })
    ElMessage.success('草稿已保存')
  } finally { saving.value = false }
}
/** 校验结果中的 item 含用户可编辑的节点名，拼 HTML 前必须实体转义，避免 XSS */
const escapeHtml = (value: any): string => String(value ?? '')
  .replace(/&/g, '&amp;')
  .replace(/</g, '&lt;')
  .replace(/>/g, '&gt;')
  .replace(/"/g, '&quot;')
  .replace(/'/g, '&#39;')

const doValidate = async () => {
  validating.value = true
  try {
    const issues: any[] = await defValidate(buildContent()) as any
    const list = issues || []
    const errs = list.filter(i => i.level === 'ERROR')
    const warns = list.filter(i => i.level === 'WARN')
    if (errs.length || warns.length) {
      const lines = [
        ...errs.map(e => `<div>[未通过] ${escapeHtml(e.item)}</div>`),
        ...warns.map(w => `<div>[警告] ${escapeHtml(w.item)}</div>`)
      ]
      ElMessageBox.alert(lines.join(''), errs.length ? '校验未通过' : '校验提示（警告）', {
        dangerouslyUseHTMLString: true,
        type: errs.length ? 'warning' : 'info'
      })
    } else {
      ElMessage.success('校验全部通过')
    }
  } finally { validating.value = false }
}
const doPublish = async () => {
  await defPublish(route.params.id as any)
  ElMessage.success('发布成功')
  const d: any = await defDetail(route.params.id as any)
  def.value = d
}

onMounted(async () => {
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('click', hideContextMenu)
  window.addEventListener('scroll', hideContextMenu, true)
  window.addEventListener('resize', hideContextMenu)
  suppressHistory = true
  const d: any = await defDetail(route.params.id)
  def.value = d
  contentToCanvas(d.content)
  forms.value = await formList() as any
  // 表单定义加载后才拿得到字段列表，此时统一补齐权限默认值（仍在 suppressHistory 保护内）
  flowNodes.value.forEach(n => ensureFieldPerm(n.data))
  await syncHistoryBaseline()
  if (!localStorage.getItem(GUIDE_STORAGE_KEY)) guideVisible.value = true
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('click', hideContextMenu)
  window.removeEventListener('scroll', hideContextMenu, true)
  window.removeEventListener('resize', hideContextMenu)
  if (historyTimer) clearTimeout(historyTimer)
  if (guideTimer) clearTimeout(guideTimer)
})
</script>

<style scoped>
.designer-page { display: flex; flex-direction: column; height: calc(100vh - 130px); background: var(--mfp-color-bg-card); border-radius: 6px; overflow: hidden; }
.d-topbar { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 12px; padding: 10px 16px; border-bottom: 1px solid var(--mfp-color-border); }
.d-body { flex: 1; display: flex; min-height: 0; }
.palette { width: 170px; border-right: 1px solid var(--mfp-color-border); padding: 12px; overflow-y: auto; }
.palette-title { font-size: 12px; color: var(--mfp-color-text-secondary); margin-bottom: 8px; font-weight: 600; }
.palette-item { display: flex; align-items: center; gap: 8px; padding: 8px 10px; border: 1px solid var(--mfp-color-border); border-radius: 6px; margin-bottom: 8px; font-size: 13px; cursor: grab; user-select: none; }
.palette-item:hover { border-color: var(--mfp-color-primary); color: var(--mfp-color-primary); }
.sw { width: 12px; height: 12px; border-radius: 3px; border: 2px solid; }
.canvas-wrap { flex: 1; min-width: 0; position: relative; }
.flow-canvas { width: 100%; height: 100%; background: var(--mfp-color-bg-card); }
.prop-panel { width: 330px; border-left: 1px solid var(--mfp-color-border); padding: 12px; overflow-y: auto; }
.prop-title { font-weight: 600; margin-bottom: 10px; }
.perm-row { display: flex; align-items: center; gap: 6px; margin-bottom: 6px; font-size: 12px; }

/* 右键菜单（固定定位，颜色全部使用主题 token） */
.ctx-menu {
  position: fixed;
  z-index: 3000;
  min-width: 160px;
  padding: 4px 0;
  background: var(--mfp-color-bg-card);
  border: 1px solid var(--mfp-color-border);
  border-radius: 6px;
  box-shadow: var(--mfp-shadow-md);
  font-size: 12px;
}
.ctx-item { padding: 7px 14px; cursor: pointer; color: var(--mfp-color-text-primary); white-space: nowrap; }
.ctx-item:hover { background: var(--mfp-color-bg-muted); color: var(--mfp-color-primary); }
.ctx-item.ctx-disabled { color: var(--mfp-color-text-tertiary); cursor: not-allowed; }
.ctx-sep { height: 1px; margin: 3px 0; background: var(--mfp-color-border); }

/* 对齐辅助线 */
.guide-line { position: absolute; pointer-events: none; z-index: 20; }
.guide-v { top: 0; bottom: 0; border-left: 1px dashed var(--mfp-color-primary); }
.guide-h { left: 0; right: 0; border-top: 1px dashed var(--mfp-color-primary); }

/* Vue Flow 主题适配：连线 / 标签 / 手柄 / 控件 */
.flow-canvas :deep(.vue-flow__node) { cursor: grab; }
.flow-canvas :deep(.vue-flow__node.dragging) { cursor: grabbing; }
.flow-canvas :deep(.vue-flow__edge-path) { stroke: var(--mfp-color-slate-400); stroke-width: 1.6; }
.flow-canvas :deep(.vue-flow__edge.selected .vue-flow__edge-path) { stroke: var(--mfp-color-primary); stroke-width: 2; }
.flow-canvas :deep(.vue-flow__edge.sim-edge-visited .vue-flow__edge-path) { stroke: var(--mfp-color-success); stroke-width: 2.4; }
.flow-canvas :deep(.vue-flow__edge-text) { font-size: 11px; fill: var(--mfp-color-text-secondary); }
.flow-canvas :deep(.vue-flow__edge-textbg) { fill: var(--mfp-color-bg-card); }
.flow-canvas :deep(.vue-flow__edge-textwrapper) { cursor: pointer; }
.flow-canvas :deep(.vue-flow__connection-path) { stroke: var(--mfp-color-primary); stroke-width: 1.6; }
.flow-canvas :deep(.vue-flow__handle) { width: 10px; height: 10px; background: var(--mfp-color-primary); border: 2px solid var(--mfp-color-bg-card); }
.flow-canvas :deep(.vue-flow__handle:hover) { background: var(--mfp-color-primary-hover); }
.flow-canvas :deep(.vue-flow__controls-button) { background: var(--mfp-color-bg-card); border-bottom: 1px solid var(--mfp-color-border); fill: var(--mfp-color-text-secondary); }
.flow-canvas :deep(.vue-flow__controls-button:hover) { background: var(--mfp-color-bg-hover); fill: var(--mfp-color-primary); }
.flow-canvas :deep(.vue-flow__minimap) { background: var(--mfp-color-bg-muted); border: 1px solid var(--mfp-color-border); border-radius: 6px; }
.flow-canvas :deep(.vue-flow__minimap-mask) { fill: var(--mfp-color-overlay); }
.flow-canvas :deep(.vue-flow__minimap-node) { fill: var(--mfp-color-slate-400); }

/* 连线条件弹窗：表达式编辑 + 可用变量选择器 */
.edge-cond-tip { margin-bottom: 8px; line-height: 1.6; }
.var-picker { margin-top: 14px; }
.var-picker-title { font-size: 13px; font-weight: 600; color: var(--mfp-color-text-primary); margin-bottom: 8px; }
.var-list {
  margin-top: 8px;
  max-height: 220px;
  overflow-y: auto;
  border: 1px solid var(--mfp-color-border);
  border-radius: 6px;
}
.var-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  font-size: 12px;
  cursor: pointer;
  color: var(--mfp-color-text-primary);
  border-bottom: 1px solid var(--mfp-color-border-light);
}
.var-item:last-child { border-bottom: none; }
.var-item:hover { background: var(--mfp-color-bg-hover); color: var(--mfp-color-primary); }
.var-key { font-family: ui-monospace, SFMono-Regular, Consolas, monospace; font-weight: 600; color: var(--mfp-color-primary); }
.var-label { flex: 1; color: var(--mfp-color-text-secondary); }
.var-type {
  padding: 1px 6px;
  border: 1px solid var(--mfp-color-primary-border);
  border-radius: 3px;
  background: var(--mfp-color-primary-bg);
  color: var(--mfp-color-primary);
  font-size: 11px;
}
.var-empty { padding: 16px 10px; text-align: center; font-size: 12px; color: var(--mfp-color-text-tertiary); }

/* 节点标签颜色选择器 */
.tag-colors { display: flex; flex-wrap: wrap; gap: 6px; }
.tag-color {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border: 1px solid;
  border-radius: var(--mfp-radius-sm);
  font-size: var(--mfp-font-size-xs);
  cursor: pointer;
  user-select: none;
  transition: box-shadow var(--mfp-motion-fast) var(--mfp-motion-easing);
}
.tag-color--active { box-shadow: 0 0 0 2px var(--mfp-color-primary); }
</style>
