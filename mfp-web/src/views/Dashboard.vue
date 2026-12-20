<template>
  <div>
    <div class="page-head u-flex u-justify-between u-items-center u-mb-14px">
      <div>
        <span  class="u-text-lg u-font-semibold">{{ greeting }}，{{ authStore.me?.name }}</span>
        <span class="muted u-ml-2">今天有 {{ todoCount }} 个待办</span>
      </div>
      <div>
        <el-button @click="resetDialog = true">恢复默认</el-button>
        <el-button v-if="!editing" type="primary" @click="editing = true">
          <AppIcon name="EditPen" class="u-mr-1" />编辑布局
        </el-button>
        <template v-else>
          <el-button @click="marketVisible = true"><AppIcon name="Plus" class="u-mr-1" />添加组件</el-button>
          <el-button @click="cancelEdit">取消</el-button>
          <el-button type="primary" @click="saveLayout">保存布局</el-button>
        </template>
      </div>
    </div>

    <el-alert v-if="editing" type="info" :closable="false" class="u-mb-3"
              title="编辑模式：点击组件右上角 × 移除，使用左右箭头调整宽度，上下箭头调整顺序" />

    <ErrorState v-if="pageError" :error="pageError" @retry="load" />

    <LoadingState v-else-if="pageLoading && !widgets.length" type="grid" :columns="3" />

    <div v-else class="grid" :class="{ editing }">
      <div v-for="(w, i) in widgets" :key="w.code + i" class="widget" :class="{ editing }"
           :style="{ gridColumn: `span ${w.w || 4}` }">
        <div class="w-head">
          <span>{{ compName(w.code) }}</span>
          <span v-if="editing" class="w-ops">
            <el-button text size="small" aria-label="上移" @click="move(i, -1)"><AppIcon name="ArrowUp" /></el-button>
            <el-button text size="small" aria-label="下移" @click="move(i, 1)"><AppIcon name="ArrowDown" /></el-button>
            <el-button text size="small" aria-label="缩窄" @click="resize(w, -2)"><AppIcon name="ArrowLeft" /></el-button>
            <el-button text size="small" aria-label="加宽" @click="resize(w, 2)"><AppIcon name="ArrowRight" /></el-button>
            <el-button text size="small" type="danger" aria-label="移除" @click="widgets.splice(i, 1)"><AppIcon name="Close" /></el-button>
          </span>
        </div>
        <div class="w-body">
          <!-- 单个组件加载失败：错误态可重试，不再空白 -->
          <ErrorState v-if="widgetErrors[w.code]" :error="widgetErrors[w.code]!" size="sm" @retry="loadWidget(w.code)" />
          <template v-else>
            <!-- 我的待办 -->
            <template v-if="w.code === 'my_todo'">
              <template v-if="widgetData['my_todo']">
                <div v-for="t in (widgetData['my_todo'].list || [])" :key="t.id" class="todo-row">
                  <span class="u-tag-primary">{{ t.nodeName }}</span>
                  <span class="u-flex-1 u-overflow-hidden u-ellipsis-text u-nowrap">{{ t.title }}</span>
                  <el-button text type="primary" @click="$router.push(`/todo/detail/${t.id}`)">处理</el-button>
                </div>
                <EmptyState v-if="!(widgetData['my_todo'].list || []).length" size="sm"
                            icon="CircleCheck" text="暂无待办" hint="新的审批任务到达后会显示在这里" />
              </template>
              <LoadingState v-else type="list" :rows="3" />
            </template>
            <!-- 本月概览 -->
            <div v-else-if="w.code === 'month_stat'" class="u-flex u-justify-around u-text-center u-p-14px-0">
              <div><div class="stat">{{ widgetData['month_stat']?.initiated ?? 0 }}</div><div class="muted">发起</div></div>
              <div><div class="stat u-text-success">{{ widgetData['month_stat']?.completed ?? 0 }}</div><div class="muted">办结</div></div>
              <div><div class="stat u-text-warning">{{ widgetData['month_stat']?.running ?? 0 }}</div><div class="muted">进行中</div></div>
            </div>
            <!-- 快捷入口 -->
            <div v-else-if="w.code === 'quick_links'" class="quick-grid">
              <div v-for="l in (widgetData['quick_links']?.links || [])" :key="l.code" class="quick"
                   @click="quickTo(l.code)">{{ l.name }}</div>
            </div>
            <!-- 公告 / 常用流程 / 通讯录 / 我的申请 -->
            <template v-else>
              <div v-for="(n, j) in itemsOf(w.code)" :key="j" class="todo-row">
                <span class="u-flex-1 u-overflow-hidden u-ellipsis-text u-nowrap">
                  {{ n.title || n.name }} <span class="muted" v-if="n.date">{{ n.date }}</span>
                </span>
                <el-button v-if="w.code === 'common_flow'" text type="primary" @click="openStartFlow(n)">发起</el-button>
              </div>
              <EmptyState v-if="!itemsOf(w.code).length" size="sm" />
            </template>
          </template>
        </div>
      </div>
    </div>

    <!-- 组件市场 -->
    <el-dialog v-model="marketVisible" title="添加组件" width="560">
      <el-table empty-text="暂无数据" :data="components" size="small">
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
      <el-table empty-text="暂无数据" :data="templates" size="small" @row-click="applyTpl">
        <el-table-column prop="name" label="模板" />
        <el-table-column prop="scope" label="维度" width="120" />
        <el-table-column label="" width="120">
          <template #default="{ row }"><el-button size="small" type="primary">应用此模板</el-button></template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 发起流程：公共组件（流程实例页复用同一弹窗） -->
    <StartFlowDialog
      v-model="startVisible"
      :proc-key="startProcKey"
      :proc-name="startProcName"
      @success="onStartSuccess"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  portalComponents, portalLayout, portalSaveLayout, portalTemplates,
  portalApplyTemplate, widgetData as fetchWidgetData, todoPage
} from '../api'
import { useAuthStore } from '../stores/auth'
import AppIcon from '../components/AppIcon.vue'
import EmptyState from '../components/EmptyState.vue'
import ErrorState from '../components/ErrorState.vue'
import LoadingState from '../components/LoadingState.vue'
import StartFlowDialog from '../components/StartFlowDialog.vue'
import { toAppError, type AppError } from '../utils/error'
import { safeJsonParse } from '../utils/format'

const authStore = useAuthStore()
const router = useRouter()
const editing = ref(false)
const marketVisible = ref(false)
const resetDialog = ref(false)
const components = ref<any[]>([])
const templates = ref<any[]>([])
const widgets = ref<any[]>([])
const widgetDataMap = ref<Record<string, any>>({})
const widgetErrors = ref<Record<string, AppError>>({})
const pageLoading = ref(false)
const pageError = ref<AppError | null>(null)
const original = ref<any[]>([])
const todoCount = ref(0)

// ── 发起流程：公共组件 StartFlowDialog；这里只负责开关与入口参数 ──
const startVisible = ref(false)
/** 指定流程标识（常用流程 widget 传入），为空则由组件加载已发布流程供选择 */
const startProcKey = ref('')
const startProcName = ref('')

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

/**
 * widget 列表数据：后端 items 为空时回落到默认项。
 * 注意不能用 `items || defaultItems()`——空数组是真值，会让 common_flow 的默认项失效。
 */
const itemsOf = (code: string): any[] => {
  const items = widgetData.value[code]?.items
  return Array.isArray(items) && items.length ? items : defaultItems(code)
}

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
  if (code === 'start_flow') void openStartFlow(null)
  else if (code === 'message') router.push('/msg')
  else if (code === 'survey') router.push('/wf/survey')
  else ElMessage.info('即将上线')
}

// ── 发起流程：打开入口（表单加载/提交由 StartFlowDialog 组件负责） ──
/**
 * 打开发起流程弹窗（常用流程 widget 与快捷入口共用）
 * @param n 常用流程条目，含 procKey / name；为 null 时走「选择已发布流程」
 */
const openStartFlow = (n: any) => {
  startProcKey.value = String(n?.procKey || '').trim()
  startProcName.value = String(n?.name || n?.title || '').trim()
  startVisible.value = true
}

/** 发起成功后刷新待办数（沿用 load() 的同一接口与写回口径） */
const onStartSuccess = () => { void refreshTodo() }

/** 提交成功后刷新待办数（沿用 load() 的同一接口与写回口径） */
const refreshTodo = async () => {
  try {
    const todo: any = await todoPage({ pageNum: 1, pageSize: 5 })
    todoCount.value = todo?.total ?? 0
    if (widgets.value.some((w: any) => w.code === 'my_todo')) {
      widgetDataMap.value['my_todo'] = { list: todo?.list || [] }
      delete widgetErrors.value['my_todo']
    }
  } catch (e) {
    // 刷新失败不影响提交结果，错误提示由 http 拦截器统一处理
  }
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

/** 单个 widget 数据加载：失败时记录错误态，可单独重试 */
const loadWidget = async (code: string) => {
  delete widgetErrors.value[code]
  try {
    // 注意：widgetData 是 computed（模板用），API 函数已重命名为 fetchWidgetData，避免命名冲突
    widgetDataMap.value[code] = await fetchWidgetData(code) as any
  } catch (e) {
    widgetErrors.value[code] = toAppError(e)
    widgetDataMap.value[code] = {}
  }
}

const load = async () => {
  pageLoading.value = true
  pageError.value = null
  try {
    const layout: any = await portalLayout('DEFAULT')
    // 历史脏数据降级为空布局，不阻塞首屏
    const parsed: any = safeJsonParse(layout.layoutJson, {})
    widgets.value = parsed.widgets || []
    original.value = JSON.parse(JSON.stringify(widgets.value))

    const [comps, tpls, todo] = await Promise.all([
      portalComponents(), portalTemplates(), todoPage({ pageNum: 1, pageSize: 5 }),
    ])
    components.value = comps as any
    templates.value = tpls as any
    todoCount.value = (todo as any).total

    // 组件数据并行加载（V1.0 为串行 for + await，N 个 widget 首屏随 N 线性变慢）
    await Promise.all(widgets.value.map((w: any) => loadWidget(w.code)))
    if (widgets.value.some((w: any) => w.code === 'my_todo')) {
      widgetDataMap.value['my_todo'] = { list: (todo as any).list || [] }
      delete widgetErrors.value['my_todo']
    }
  } catch (e) {
    pageError.value = toAppError(e)
  } finally {
    pageLoading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.grid { display: grid; grid-template-columns: repeat(12, 1fr); gap: 12px; }
.widget { background: var(--mfp-color-bg-card); border-radius: 6px; box-shadow: var(--mfp-shadow-sm); min-height: 120px; }
.widget.editing { border: 1.5px dashed var(--mfp-color-primary); }
.w-head { display: flex; justify-content: space-between; align-items: center; padding: 12px 14px 0; font-weight: 600; font-size: 14px; }
.w-body { padding: 12px 14px; }
.todo-row { display: flex; align-items: center; gap: 8px; padding: 7px 0; border-bottom: 1px dashed var(--mfp-color-border-light); font-size: 13px; }
.todo-row:last-child { border-bottom: none; }
.tag-blue { background: var(--mfp-color-primary-bg); color: var(--mfp-color-primary); font-size: 12px; padding: 1px 7px; border-radius: 4px; white-space: nowrap; }
.stat { font-size: 24px; font-weight: 700; }
.quick-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 8px; }
.quick { text-align: center; padding: 12px 4px; border-radius: 6px; cursor: pointer; color: var(--mfp-color-text-secondary); font-size: 12px; }
.quick:hover { background: var(--mfp-color-primary-bg); color: var(--mfp-color-primary); }
</style>
