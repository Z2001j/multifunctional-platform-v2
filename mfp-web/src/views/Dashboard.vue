<template>
  <div>
    <div class="page-head" style="display:flex;justify-content:space-between;align-items:center;margin-bottom:14px;">
      <div>
        <span style="font-size:18px;font-weight:600;">{{ greeting }}，{{ authStore.me?.name }}</span>
        <span class="muted" style="margin-left:8px;">今天有 {{ todoCount }} 个待办</span>
      </div>
      <div>
        <el-button @click="resetDialog = true">恢复默认</el-button>
        <el-button v-if="!editing" type="primary" @click="editing = true">✏️ 编辑布局</el-button>
        <template v-else>
          <el-button @click="marketVisible = true">＋ 添加组件</el-button>
          <el-button @click="cancelEdit">取消</el-button>
          <el-button type="primary" @click="saveLayout">保存布局</el-button>
        </template>
      </div>
    </div>

    <el-alert v-if="editing" type="info" :closable="false" style="margin-bottom:12px;"
              title="编辑模式：点击组件右上角 ✕ 移除，使用 ◀ ▶ 调整宽度，▲ ▼ 调整顺序" />

    <div class="grid" :class="{ editing }">
      <div v-for="(w, i) in widgets" :key="w.code + i" class="widget" :class="{ editing }"
           :style="{ gridColumn: `span ${w.w || 4}` }">
        <div class="w-head">
          <span>{{ compName(w.code) }}</span>
          <span v-if="editing" class="w-ops">
            <el-button text size="small" @click="move(i, -1)">▲</el-button>
            <el-button text size="small" @click="move(i, 1)">▼</el-button>
            <el-button text size="small" @click="resize(w, -2)">◀</el-button>
            <el-button text size="small" @click="resize(w, 2)">▶</el-button>
            <el-button text size="small" type="danger" @click="widgets.splice(i, 1)">✕</el-button>
          </span>
        </div>
        <div class="w-body">
          <!-- 我的待办 -->
          <template v-if="w.code === 'my_todo'">
            <div v-if="widgetData['my_todo']" class="todo-list">
              <div v-for="t in (widgetData['my_todo'].list || [])" :key="t.id" class="todo-row">
                <span class="tag-blue">{{ t.nodeName }}</span>
                <span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">{{ t.title }}</span>
                <el-button text type="primary" @click="$router.push(`/todo/detail/${t.id}`)">处理</el-button>
              </div>
              <div v-if="!(widgetData['my_todo'].list || []).length" class="muted" style="padding:12px 0;">暂无待办 🎉</div>
            </div>
          </template>
          <!-- 本月概览 -->
          <div v-else-if="w.code === 'month_stat'" style="display:flex;justify-content:space-around;text-align:center;padding:14px 0;">
            <div><div class="stat">{{ widgetData['month_stat']?.initiated ?? 0 }}</div><div class="muted">发起</div></div>
            <div><div class="stat" style="color:#16A34A">{{ widgetData['month_stat']?.completed ?? 0 }}</div><div class="muted">办结</div></div>
            <div><div class="stat" style="color:#D97706">{{ widgetData['month_stat']?.running ?? 0 }}</div><div class="muted">进行中</div></div>
          </div>
          <!-- 快捷入口 -->
          <div v-else-if="w.code === 'quick_links'" class="quick-grid">
            <div v-for="l in (widgetData['quick_links']?.links || [])" :key="l.code" class="quick"
                 @click="quickTo(l.code)">{{ l.name }}</div>
          </div>
          <!-- 公告 / 常用流程 / 通讯录 / 我的申请 -->
          <template v-else>
            <div v-for="(n, j) in (widgetData[w.code]?.items || defaultItems(w.code))" :key="j" class="todo-row">
              <span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">
                {{ n.title || n.name }} <span class="muted" v-if="n.date">{{ n.date }}</span>
              </span>
              <el-button v-if="w.code === 'common_flow'" text type="primary" @click="openStartFlow(n)">发起</el-button>
            </div>
          </template>
        </div>
      </div>
    </div>

    <!-- 组件市场 -->
    <el-dialog v-model="marketVisible" title="添加组件" width="560">
      <el-table :data="components" size="small">
        <el-table-column prop="name" label="组件" />
        <el-table-column prop="category" label="分类" width="100" />
        <el-table-column label="" width="100">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="addWidget(row)">添加</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 恢复默认 -->
    <el-dialog v-model="resetDialog" title="选择默认布局模板" width="720">
      <el-table :data="templates" size="small" @row-click="applyTpl">
        <el-table-column prop="name" label="模板" />
        <el-table-column prop="scope" label="维度" width="120" />
        <el-table-column label="" width="120">
          <template #default="{ row }"><el-button size="small" type="primary">应用此模板</el-button></template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 发起流程 -->
    <el-dialog v-model="startVisible" title="发起流程" width="520">
      <el-form label-width="90px">
        <el-form-item label="流程"><el-input v-model="startForm.procKey" placeholder="流程标识" /></el-form-item>
        <el-form-item label="标题"><el-input v-model="startForm.title" /></el-form-item>
        <el-form-item label="申请标题"><el-input v-model="startForm.formData.title" /></el-form-item>
        <el-form-item label="申请金额"><el-input-number v-model="startForm.formData.amount" :min="0" /></el-form-item>
        <el-form-item label="申请理由"><el-input v-model="startForm.formData.reason" type="textarea" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="startVisible = false">取消</el-button>
        <el-button type="primary" @click="doStart">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  portalComponents, portalLayout, portalSaveLayout, portalTemplates,
  portalApplyTemplate, widgetData, todoPage, startInstance
} from '../api'
import { useAuthStore } from '../stores/auth'

const authStore = useAuthStore()
const router = useRouter()
const editing = ref(false)
const marketVisible = ref(false)
const resetDialog = ref(false)
const components = ref<any[]>([])
const templates = ref<any[]>([])
const widgets = ref<any[]>([])
const widgetDataMap = ref<Record<string, any>>({})
const original = ref<any[]>([])
const todoCount = ref(0)
const startVisible = ref(false)
const startForm = reactive({ procKey: 'purchase_apply', title: '', formData: { title: '', amount: 0, reason: '' } as any })

const widgetData = computed(() => widgetDataMap.value)
const greeting = computed(() => {
  const h = new Date().getHours()
  return h < 12 ? '上午好' : h < 18 ? '下午好' : '晚上好'
})

const compName = (code: string) =>
  ({ my_todo: '我的待办', month_stat: '本月概览', quick_links: '快捷入口', common_flow: '常用流程', notice: '公告栏', contacts: '部门通讯录', my_apply: '我的申请' } as any)[code] || code

const defaultItems = (code: string) => ({
  common_flow: [
    { name: '采购申请', procKey: 'purchase_apply' }
  ],
  contacts: [], my_apply: []
} as any)[code] || []

const move = (i: number, d: number) => {
  const j = i + d
  if (j < 0 || j >= widgets.value.length) return
  const arr = widgets.value
  ;[arr[i], arr[j]] = [arr[j], arr[i]]
}
const resize = (w: any, d: number) => {
  w.w = Math.min(12, Math.max(2, (w.w || 4) + d))
}
const addWidget = (c: any) => {
  if (widgets.value.some(w => w.code === c.code)) return ElMessage.info('已添加该组件')
  widgets.value.push({ code: c.code, w: c.defaultW })
}
const quickTo = (code: string) => {
  if (code === 'start_flow') startVisible.value = true
  else if (code === 'message') router.push('/msg')
  else if (code === 'survey') router.push('/wf/survey')
  else ElMessage.info('即将上线')
}
const openStartFlow = (n: any) => {
  startForm.procKey = n.procKey || 'purchase_apply'
  startVisible.value = true
}
const doStart = async () => {
  startForm.title = startForm.formData.title
  await startInstance(startForm)
  ElMessage.success('已提交，待办已生成')
  startVisible.value = false
}

const cancelEdit = () => {
  widgets.value = JSON.parse(JSON.stringify(original.value))
  editing.value = false
}
const saveLayout = async () => {
  await portalSaveLayout({ slot: 'DEFAULT', layoutJson: JSON.stringify({ cols: 12, widgets: widgets.value }) })
  original.value = JSON.parse(JSON.stringify(widgets.value))
  editing.value = false
  ElMessage.success('布局已保存')
}
const applyTpl = async (row: any) => {
  await portalApplyTemplate({ slot: 'DEFAULT', templateId: row.id })
  resetDialog.value = false
  await load()
  ElMessage.success('已应用模板')
}

const load = async () => {
  const layout: any = await portalLayout('DEFAULT')
  const parsed = JSON.parse(layout.layoutJson || '{}')
  widgets.value = parsed.widgets || []
  original.value = JSON.parse(JSON.stringify(widgets.value))

  const [comps, tpls, todo] = await Promise.all([portalComponents(), portalTemplates(), todoPage({ pageNum: 1, pageSize: 5 })])
  components.value = comps as any
  templates.value = tpls as any
  todoCount.value = (todo as any).total

  // 组件数据
  for (const w of widgets.value) {
    if (!widgetDataMap.value[w.code]) {
      try { widgetDataMap.value[w.code] = await widgetData(w.code) as any } catch { widgetDataMap.value[w.code] = {} }
    }
  }
  if (widgets.value.some(w => w.code === 'my_todo')) {
    widgetDataMap.value['my_todo'] = { list: (todo as any).list || [] }
  }
}

onMounted(load)
</script>

<style scoped>
.grid { display: grid; grid-template-columns: repeat(12, 1fr); gap: 12px; }
.widget { background: #fff; border-radius: 6px; box-shadow: 0 1px 3px rgba(0,0,0,.08); min-height: 120px; }
.widget.editing { border: 1.5px dashed #2563EB; }
.w-head { display: flex; justify-content: space-between; align-items: center; padding: 12px 14px 0; font-weight: 600; font-size: 14px; }
.w-body { padding: 12px 14px; }
.todo-row { display: flex; align-items: center; gap: 8px; padding: 7px 0; border-bottom: 1px dashed #F3F4F6; font-size: 13px; }
.todo-row:last-child { border-bottom: none; }
.tag-blue { background: #EFF6FF; color: #2563EB; font-size: 12px; padding: 1px 7px; border-radius: 4px; white-space: nowrap; }
.stat { font-size: 24px; font-weight: 700; }
.quick-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 8px; }
.quick { text-align: center; padding: 12px 4px; border-radius: 6px; cursor: pointer; color: #6B7280; font-size: 12px; }
.quick:hover { background: #EFF6FF; color: #2563EB; }
</style>
