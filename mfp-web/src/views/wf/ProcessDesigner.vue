<template>
  <div class="designer-page">
    <!-- 顶栏 -->
    <div class="d-topbar">
      <el-button text @click="$router.back()">← 返回</el-button>
      <b>{{ def?.name }}（v{{ def?.version }} · {{ statusText }}）</b>
      <div style="flex:1"></div>
      <el-button @click="doValidate" :loading="validating">校验</el-button>
      <el-button @click="doSave" :loading="saving" :disabled="def?.status === 'PUBLISHED'">保存草稿</el-button>
      <el-button type="primary" @click="doPublish" :disabled="def?.status === 'PUBLISHED'">发布</el-button>
    </div>

    <div class="d-body">
      <!-- 左：节点库 -->
      <div class="palette">
        <div class="palette-title">节点库（拖入/点击添加）</div>
        <div v-for="p in palette" :key="p.type" class="palette-item" @click="addNode(p)">
          <span class="sw" :style="{ borderColor: p.color }"></span>{{ p.label }}
        </div>
        <el-divider />
        <div class="palette-title">操作说明</div>
        <div class="muted" style="font-size:12px;line-height:2">
          点击节点选中 → 右侧编辑属性<br>
          节点【→ 连接】选择目标建立连线<br>
          连线条件表达式（Aviator）<br>变量 = 表单字段，如 amount &gt; 5000<br>
          Del 删除选中节点/连线
        </div>
      </div>

      <!-- 中：画布 -->
      <div class="canvas" ref="canvasRef" @click.self="selected = null">
        <svg class="edges" :width="canvasW" :height="canvasH">
          <g v-for="(e, i) in edges" :key="i">
            <path :d="edgePath(e)" fill="none" stroke="#94A3B8" stroke-width="1.6"
                  :marker-end="'url(#arrow)' + (e.condition ? 'c' : '')" />
            <text :x="(e.fx + e.tx) / 2" :y="(e.fy + e.ty) / 2 - 6" class="edge-label"
                  @click="editEdge(e)">
              {{ e.condition ? e.condition : (e.from + ' → ' + e.to) }}
            </text>
          </g>
          <defs>
            <marker id="arrow" markerWidth="8" markerHeight="8" refX="7" refY="3" orient="auto">
              <path d="M0,0 L7,3 L0,6 Z" fill="#94A3B8" />
            </marker>
          </defs>
        </svg>
        <div v-for="n in nodes" :key="n.key" class="wf-node" :class="{ selected: selected?.key === n.key, start: n.type === 'START', end: n.type === 'END', gateway: n.type === 'EXCLUSIVE_GATEWAY' }"
             :style="{ left: n.x + 'px', top: n.y + 'px' }" @click="selected = n">
          <div class="n-name" v-if="n.type !== 'EXCLUSIVE_GATEWAY'">{{ n.name || n.key }}</div>
          <div class="n-name" v-else style="text-align:center">◆</div>
          <div class="n-type">{{ typeLabel(n.type) }}</div>
          <div class="n-meta" v-if="n.type === 'APPROVAL' || n.type === 'HANDLE'">
            处理人: {{ assigneeText(n) }}<br>
            <span v-if="n.formKey">表单: {{ n.formKey }}</span>
          </div>
          <div class="n-ops">
            <el-dropdown trigger="click" @command="cmd => nodeCmd(cmd, n)">
              <span>⋯</span>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="connect">→ 连接到…</el-dropdown-item>
                  <el-dropdown-item command="del" divided>删除节点</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </div>
        <div v-if="connecting" class="connect-tip">选择目标节点建立连线（点击空白取消）</div>
      </div>

      <!-- 右：属性面板 -->
      <div class="prop-panel" v-if="selected">
        <div class="prop-title">节点属性 · {{ selected.name || selected.key }}</div>
        <el-tabs v-model="ptab">
          <el-tab-pane label="基本" name="basic">
            <el-form label-width="80px" size="small">
              <el-form-item label="节点key"><el-input v-model="selected.key" :disabled="selected.type === 'START' || selected.type === 'END'" /></el-form-item>
              <el-form-item label="名称"><el-input v-model="selected.name" /></el-form-item>
            </el-form>
          </el-tab-pane>
          <el-tab-pane label="处理人" name="assignee" v-if="selected.type === 'APPROVAL' || selected.type === 'HANDLE'">
            <el-form label-width="80px" size="small">
              <el-form-item label="类型">
                <el-select v-model="selected.assignee.type" style="width:100%">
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
                <el-select v-model="selected.assignee.policy" style="width:100%">
                  <el-option label="或签（任一同意）" value="ANY" /><el-option label="会签（全部同意）" value="ALL" /><el-option label="依次逐个审批" value="SEQUENCE" />
                </el-select>
              </el-form-item>
            </el-form>
          </el-tab-pane>
          <el-tab-pane label="表单/按钮" name="form" v-if="selected.type === 'APPROVAL' || selected.type === 'HANDLE'">
            <el-form label-width="80px" size="small">
              <el-form-item label="绑定表单">
                <el-select v-model="selected.formKey" style="width:100%" clearable>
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
                <el-select v-model="selected.message.template" style="width:100%" clearable>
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
          <el-tab-pane label="字段权限" name="perm" v-if="selected.type === 'APPROVAL' || selected.type === 'HANDLE'">
            <div class="muted" style="margin-bottom:6px">view/edit：all / related / role:XXX / never（服务端强制执行）</div>
            <div v-for="f in fieldsOf(selected.formKey)" :key="f.key" class="perm-row">
              <span style="width:90px">{{ f.label }}</span>
              <el-select v-model="selected.fieldPerm[f.key].view" size="small" style="width:100px">
                <el-option label="所有人" value="all" /><el-option label="相关人" value="related" /><el-option label="不可见" value="never" />
              </el-select>
              <el-select v-model="selected.fieldPerm[f.key].edit" size="small" style="width:100px">
                <el-option label="所有人" value="all" /><el-option label="相关人" value="related" /><el-option label="禁止" value="never" />
              </el-select>
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
    </div>

    <!-- 连线条件 -->
    <el-dialog v-model="edgeDialog" title="连线条件" width="460">
      <el-input v-model="edgeCond" placeholder="Aviator 表达式，留空 = 无条件（如 amount > 5000）" />
      <template #footer>
        <el-button @click="removeEdge()">删除连线</el-button>
        <el-button type="primary" @click="saveEdge">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { defDetail, defSave, defPublish, defValidate, formList } from '../../api'

const route = useRoute()
const def = ref<any>(null)
const nodes = ref<any[]>([])
const edges = ref<any[]>([])
const selected = ref<any>(null)
const connecting = ref<any>(null)
const forms = ref<any[]>([])
const ptab = ref('basic')
const saving = ref(false)
const validating = ref(false)
const edgeDialog = ref(false)
const edgeCond = ref('')
const edgeEditing = ref<any>(null)

const ALL_BUTTONS = ['SUBMIT', 'AGREE', 'REJECT', 'TRANSFER', 'RECALL', 'TERMINATE', 'SAVE', 'URGE']
const BTN_LABEL: Record<string, string> = {
  SUBMIT: '提交', AGREE: '同意', REJECT: '驳回', TRANSFER: '转审',
  RECALL: '撤回', TERMINATE: '撤单', SAVE: '保存', URGE: '催办'
}
const palette = [
  { type: 'APPROVAL', label: '审批节点', color: '#2563EB' },
  { type: 'HANDLE', label: '处理节点', color: '#2563EB' },
  { type: 'CC', label: '抄送节点', color: '#16A34A' },
  { type: 'SERVICE', label: '服务节点', color: '#D97706' },
  { type: 'EXCLUSIVE_GATEWAY', label: '排他网关', color: '#D97706' },
  { type: 'PARALLEL_GATEWAY', label: '并行网关', color: '#D97706' }
]
const typeLabel = (t: string) => ({
  START: '开始', END: '结束', APPROVAL: '审批', HANDLE: '处理', CC: '抄送',
  SERVICE: '服务', EXCLUSIVE_GATEWAY: '排他网关', PARALLEL_GATEWAY: '并行网关'
} as any)[t] || t

const canvasW = 1400
const canvasH = 600

const statusText = computed(() => ({ DRAFT: '草稿', PUBLISHED: '已发布', OFFLINE: '已下线' } as any)[def.value?.status] || '')

const nodeCenter = (n: any) => ({ x: n.x + 84, y: n.y + 34 })
const edgePath = (e: any) => {
  const f = nodes.value.find(n => n.key === e.from)
  const t = nodes.value.find(n => n.key === e.to)
  if (!f || !t) return ''
  const a = nodeCenter(f), b = nodeCenter(t)
  const mx = (a.x + b.x) / 2
  return `M ${a.x} ${a.y} C ${mx} ${a.y}, ${mx} ${b.y}, ${b.x} ${b.y}`
}
const rebuildEdgeMeta = () => {
  for (const e of edges.value) {
    const f = nodes.value.find(n => n.key === e.from)
    const t = nodes.value.find(n => n.key === e.to)
    if (f && t) {
      const a = nodeCenter(f), b = nodeCenter(t)
      e.fx = a.x; e.fy = a.y; e.tx = b.x; e.ty = b.y
    }
  }
}

const assigneeText = (n: any) => {
  const a = n.assignee
  if (!a) return '未配置'
  const label = { FIXED_USER: '人员', FORM_FIELD: '表单字段', ROLE: '角色', GROUP: '群组', CONDITION: '条件', INITIATOR: '发起人' }[a.type] || a.type
  return `${label}${a.value ? ':' + a.value : ''} · ${a.policy || 'ANY'}`
}

const fieldsOf = (formKey: string) => {
  const f = (forms.value || []).find(x => x.formKey === formKey)
  try { return JSON.parse(f?.schema || '{}').fields || [] } catch { return [] }
}

const addNode = (p: any) => {
  const key = p.type.toLowerCase() + '_' + Math.random().toString(36).slice(2, 6)
  const n: any = { key, type: p.type, name: p.label, x: 120 + Math.random() * 300, y: 100 + Math.random() * 300 }
  if (p.type === 'APPROVAL' || p.type === 'HANDLE') {
    n.assignee = { type: 'ROLE', value: '', policy: 'ANY' }
    n.buttons = ['AGREE', 'REJECT', 'SAVE']
    n.todo = true
    n.message = { template: 'todo_arrive', channels: ['INBOX'] }
    n.fieldPerm = {}
  }
  nodes.value.push(n)
  selected.value = n
}

const nodeCmd = (cmd: string, n: any) => {
  if (cmd === 'del') {
    if (n.type === 'START' || n.type === 'END') return ElMessage.warning('开始/结束节点不可删除')
    nodes.value = nodes.value.filter(x => x.key !== n.key)
    edges.value = edges.value.filter(e => e.from !== n.key && e.to !== n.key)
    if (selected.value?.key === n.key) selected.value = null
  } else if (cmd === 'connect') {
    connecting.value = n
    ElMessage.info('请点击目标节点完成连线')
  }
}

// 点击节点时若在连线模式则建立连线
const onNodeClickForConnect = (e: Event) => {
  // 由 node click handler 处理
}
import { watch } from 'vue'
watch(selected, (nv, ov) => {
  if (connecting.value && nv && nv.key !== connecting.value.key) {
    const exists = edges.value.some(e => e.from === connecting.value.key && e.to === nv.key)
    if (!exists) {
      edges.value.push({ from: connecting.value.key, to: nv.key, condition: '' })
    }
    connecting.value = null
    rebuildEdgeMeta()
  }
})

const editEdge = (e: any) => {
  edgeEditing.value = e
  edgeCond.value = e.condition || ''
  edgeDialog.value = true
}
const saveEdge = () => {
  if (edgeEditing.value) edgeEditing.value.condition = edgeCond.value.trim() || null
  edgeDialog.value = false
}
const removeEdge = () => {
  edges.value = edges.value.filter(e => e !== edgeEditing.value)
  edgeDialog.value = false
}

const buildContent = () => JSON.stringify({
  nodes: nodes.value.map(n => ({
    ...n,
    assignee: (n.type === 'APPROVAL' || n.type === 'HANDLE' || n.type === 'CC') ? n.assignee : undefined,
    buttons: (n.type === 'APPROVAL' || n.type === 'HANDLE') ? n.buttons : undefined,
    message: (n.type === 'APPROVAL' || n.type === 'HANDLE') ? n.message : undefined,
    fieldPerm: (n.type === 'APPROVAL' || n.type === 'HANDLE') ? n.fieldPerm : undefined
  })),
  flows: edges.value.map(e => ({ from: e.from, to: e.to, condition: e.condition || null }))
})

const contentToCanvas = (content: string) => {
  const model = JSON.parse(content)
  const xs = [120, 340, 560, 780, 1000]
  nodes.value = (model.nodes || []).map((n: any, i: number) => ({
    ...n,
    x: n.x ?? xs[i % xs.length],
    y: n.y ?? (120 + (i % 3) * 140),
    assignee: n.assignee || (n.type === 'APPROVAL' || n.type === 'HANDLE' ? { type: 'ROLE', value: '', policy: 'ANY' } : undefined),
    buttons: n.buttons || (n.type === 'APPROVAL' ? ['AGREE', 'REJECT'] : undefined),
    message: n.message || (n.type === 'APPROVAL' ? { template: 'todo_arrive', channels: ['INBOX'] } : undefined),
    fieldPerm: n.fieldPerm || (n.type === 'APPROVAL' ? {} : undefined)
  }))
  edges.value = (model.flows || []).map(f => ({ ...f }))
  rebuildEdgeMeta()
}

const doSave = async () => {
  saving.value = true
  try {
    await defSave(route.params.id as any, { content: buildContent() })
    ElMessage.success('草稿已保存')
  } finally { saving.value = false }
}
const doValidate = async () => {
  validating.value = true
  try {
    const issues: any = await defValidate(buildContent())
    const errs = issues.filter((i: any) => i.level === 'ERROR')
    if (errs.length) {
      ElMessageBox.alert(errs.map((e: any) => '✗ ' + e.item).join('<br>'), '校验未通过', { dangerouslyUseHTMLString: true, type: 'warning' })
    } else {
      ElMessage.success('校验全部通过 ✓')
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
  const d: any = await defDetail(route.params.id)
  def.value = d
  contentToCanvas(d.content)
  forms.value = await formList() as any
})
</script>

<style scoped>
.designer-page { display: flex; flex-direction: column; height: calc(100vh - 130px); background: #fff; border-radius: 6px; overflow: hidden; }
.d-topbar { display: flex; align-items: center; gap: 12px; padding: 10px 16px; border-bottom: 1px solid #E5E7EB; }
.d-body { flex: 1; display: flex; min-height: 0; }
.palette { width: 170px; border-right: 1px solid #E5E7EB; padding: 12px; overflow-y: auto; }
.palette-title { font-size: 12px; color: #6B7280; margin-bottom: 8px; font-weight: 600; }
.palette-item { display: flex; align-items: center; gap: 8px; padding: 8px 10px; border: 1px solid #E5E7EB; border-radius: 6px; margin-bottom: 8px; font-size: 13px; cursor: grab; }
.palette-item:hover { border-color: #2563EB; color: #2563EB; }
.sw { width: 12px; height: 12px; border-radius: 3px; border: 2px solid; }
.canvas { flex: 1; position: relative; overflow: auto;
  background-image: linear-gradient(90deg, #F3F4F6 1px, transparent 1px), linear-gradient(#F3F4F6 1px, transparent 1px);
  background-size: 20px 20px; }
.edges { position: absolute; top: 0; left: 0; pointer-events: none; }
.edge-label { font-size: 11px; fill: #6B7280; pointer-events: auto; cursor: pointer; background: #fff; }
.wf-node { position: absolute; width: 168px; background: #fff; border: 1.5px solid #2563EB; border-radius: 8px; padding: 8px 10px; font-size: 12px; box-shadow: 0 1px 3px rgba(0,0,0,.1); cursor: pointer; }
.wf-node.start, .wf-node.end { border-radius: 20px; width: 110px; text-align: center; }
.wf-node.start { border-color: #16A34A; }
.wf-node.end { border-color: #9CA3AF; }
.wf-node.selected { outline: 2px solid #2563EB; outline-offset: 2px; }
.n-name { font-size: 13px; font-weight: 600; }
.n-type { font-size: 11px; color: #9CA3AF; }
.n-meta { font-size: 11px; color: #6B7280; margin-top: 3px; line-height: 1.5; }
.n-ops { position: absolute; right: 6px; top: 4px; }
.connect-tip { position: absolute; top: 8px; left: 50%; transform: translateX(-50%); background: #FEFCE8; border: 1px dashed #EAB308; padding: 4px 12px; border-radius: 4px; font-size: 12px; }
.prop-panel { width: 330px; border-left: 1px solid #E5E7EB; padding: 12px; overflow-y: auto; }
.prop-title { font-weight: 600; margin-bottom: 10px; }
.perm-row { display: flex; align-items: center; gap: 6px; margin-bottom: 6px; font-size: 12px; }
</style>
