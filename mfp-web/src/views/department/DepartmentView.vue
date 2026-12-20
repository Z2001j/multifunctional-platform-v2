<template>
  <div v-if="!error && (!loading || treeData.length)" class="u-flex u-gap-12px u-h-calc-100vh---120px">
    <!-- 左树 -->
    <div class="page-card u-w-300px u-flexshrink-0 u-overflowy-auto">
      <div class="toolbar">
        <b>部门结构</b>
        <div>
          <el-button size="small" @click="openCreate(0)">＋ 新增部门</el-button>
        </div>
      </div>
      <el-tree ref="treeRef" :data="treeData" node-key="id" highlight-current default-expand-all
               :expand-on-click-node="false" @node-click="onSelect">
        <template #default="{ data }">
          <div  class="u-flex u-items-center u-gap-6px u-w-100pct">
            <span>{{ data.name }}</span>
            <el-tag size="small" type="info"  class="u-ml-auto">L{{ data.level }}</el-tag>
            <el-dropdown trigger="click" @command="cmd => nodeCmd(cmd, data)">
              <span class="node-ops">⋯</span>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="add" v-if="can('dept:create')">新增子部门</el-dropdown-item>
                  <el-dropdown-item command="edit" v-if="can('dept:update')">编辑</el-dropdown-item>
                  <el-dropdown-item command="disable" v-if="can('dept:update')">停用</el-dropdown-item>
                  <el-dropdown-item command="delete" divided v-if="can('dept:delete')">删除</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </template>
      </el-tree>
    </div>

    <!-- 右详情 -->
    <div class="page-card u-flex-1 u-overflowy-auto" v-if="current">
      <div class="toolbar">
        <span  class="u-text-15px u-font-semibold">部门详情 · {{ current.name }}</span>
        <el-tag size="small">第 {{ current.level }} 层 / 共 8 层上限</el-tag>
      </div>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="名称">{{ current.name }}</el-descriptions-item>
        <el-descriptions-item label="编码">{{ current.code || '—' }}</el-descriptions-item>
        <el-descriptions-item label="负责人">{{ current.managerName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ current.status }}</el-descriptions-item>
        <el-descriptions-item label="路径" :span="2"><span class="mono">{{ current.path }}</span></el-descriptions-item>
      </el-descriptions>

      <el-tabs v-model="tab"  class="u-mt-14px" @tab-change="loadTab">
        <el-tab-pane label="成员" name="members">
          <div  class="u-flex u-items-center u-gap-10px u-mb-10px">
            <el-switch v-model="includeChildren" @change="loadMembers" />
            <span  class="u-text-13px">含子部门成员</span>
          </div>
          <el-table empty-text="暂无数据" :data="members" size="small">
            <el-table-column label="长工号" min-width="170"><template #default="{ row }"><span class="mono">{{ row.longNo }}</span></template></el-table-column>
            <el-table-column label="姓名（短工号）"><template #default="{ row }">{{ row.name }}（{{ row.shortNo }}）</template></el-table-column>
            <el-table-column prop="positionName" label="岗位" />
            <el-table-column label="状态" width="80">
              <template #default="{ row }"><el-tag size="small" type="success">在职</el-tag></template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="层级查询" name="hierarchy">
          <div  class="u-font-semibold u-mb-8px">完整上级路径</div>
          <el-breadcrumb>
            <el-breadcrumb-item v-for="a in ancestors" :key="a.id">{{ a.name }}</el-breadcrumb-item>
          </el-breadcrumb>
          <div  class="u-font-semibold u-margin-14px-0-8px">下级子树</div>
          <el-tree :data="subtreeData" default-expand-all />
        </el-tab-pane>
        <el-tab-pane label="管理层查询" name="managers">
          <el-timeline  class="u-pl-6px u-mt-6px">
            <el-timeline-item v-for="(m, i) in managerChain" :key="i" :type="i === 0 ? 'primary' : ''">
              <div  class="u-font-semibold">{{ m.deptName }}</div>
              <div class="muted u-mt-1">
                负责人：{{ m.managerName || '未设置' }}
                <span class="mono" v-if="m.managerLongNo">（{{ m.managerLongNo }}）</span>
              </div>
            </el-timeline-item>
          </el-timeline>
        </el-tab-pane>
      </el-tabs>
    </div>
    <div class="page-card u-flex-1" v-else>
      <el-empty description="请选择左侧部门查看详情" />
    </div>

    <!-- 新增/编辑 -->
    <el-dialog v-model="editDialog" :title="form.id ? '编辑部门' : '新增部门'" width="520" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="名称" required><el-input v-model="form.name" /></el-form-item>
        <el-form-item label="上级部门">
          <el-tree-select v-model="form.parentId" :data="treeSelect" check-strictly  class="u-w-full" :disabled="!!form.id" />
        </el-form-item>
        <el-form-item label="部门编码"><el-input v-model="form.code" placeholder="选填" /></el-form-item>
        <el-form-item label="负责人">
          <el-select v-model="form.managerId" filterable remote :remote-method="searchEmp"  class="u-w-full" clearable placeholder="输入姓名搜索">
            <el-option v-for="e in empOptions" :key="e.id" :label="`${e.name}（${e.longNo}）`" :value="e.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="排序"><el-input-number v-model="form.sortNo" :min="0" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" /></el-form-item>
      </el-form>
      <el-alert type="danger" :closable="false" v-if="depthWarn"
                title="已达最大层级 8 层，无法再新增下级部门。" />
      <template #footer>
        <el-button @click="editDialog = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>

  <LoadingState v-if="loading && !treeData.length" type="detail" />
  <ErrorState v-else-if="error" :error="error" @retry="load" />
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { deptTree, deptCreate, deptUpdate, deptDelete, deptHierarchy, deptManagers, deptMembers, empSearch } from '../../api'
import { useAuthStore } from '../../stores/auth'
import LoadingState from '../../components/LoadingState.vue'
import ErrorState from '../../components/ErrorState.vue'
import { toAppError, type AppError } from '../../utils/error'

const authStore = useAuthStore()
const can = (code: string) => authStore.hasPerm(code)

const treeData = ref<any[]>([])
const loading = ref(false)
const error = ref<AppError | null>(null)
const current = ref<any>(null)
const tab = ref('members')
const members = ref<any[]>([])
const ancestors = ref<any[]>([])
const subtreeData = ref<any[]>([])
const managerChain = ref<any[]>([])
const includeChildren = ref(false)
const empOptions = ref<any[]>([])
const editDialog = ref(false)
const depthWarn = ref(false)
const form = reactive<any>({})

const treeSelect = computed(() => decorate(treeData.value))
function decorate(list: any[]): any[] {
  return (list || []).map(d => ({ value: d.id, label: d.name, children: decorate(d.children || []) }))
}

const load = async () => {
  loading.value = true
  error.value = null
  try {
    treeData.value = await deptTree() as any
    if (current.value) {
      const find = (list: any[]): any => list.find(d => d.id === current.value.id) ||
        (list.map(d => find(d.children || [])).find(Boolean) || null)
      current.value = find(treeData.value)
      loadTab()
    }
  } catch (e) {
    error.value = toAppError(e)
  } finally {
    loading.value = false
  }
}
const onSelect = (data: any) => { current.value = data; tab.value = 'members'; loadTab() }
const loadTab = async () => {
  if (!current.value) return
  if (tab.value === 'members') loadMembers()
  else if (tab.value === 'hierarchy') {
    const h: any = await deptHierarchy(current.value.id)
    ancestors.value = h.ancestors
    subtreeData.value = decorate(h.subtree)
  } else if (tab.value === 'managers') {
    managerChain.value = await deptManagers(current.value.id) as any
  }
}
const loadMembers = async () => {
  members.value = await deptMembers(current.value.id, includeChildren.value) as any
}

const searchEmp = async (kw: string) => {
  if (!kw) return
  empOptions.value = await empSearch(kw) as any
}

const openCreate = (parentId: number) => {
  Object.assign(form, { id: null, parentId: parentId || undefined, name: '', code: '', managerId: '', sortNo: 0, remark: '' })
  depthWarn.value = false
  editDialog.value = true
}
const nodeCmd = async (cmd: string, data: any) => {
  if (cmd === 'add') {
    openCreate(data.id)
    if (data.level >= 8) depthWarn.value = true
  } else if (cmd === 'edit') {
    Object.assign(form, data)
    editDialog.value = true
  } else if (cmd === 'disable') {
    await ElMessageBox.confirm(`确认停用部门【${data.name}】？停用后不可再被选为员工归属部门。`, '停用部门', { type: 'warning' })
    await deptUpdate(data.id, { ...data, status: 'DISABLED' })
    ElMessage.success('已停用')
    load()
  } else if (cmd === 'delete') {
    try {
      await deptDelete(data.id)
      ElMessage.success('已删除')
      current.value = null
      load()
    } catch { /* 错误提示由 http 拦截器给出 */ }
  }
}
const save = async () => {
  if (!form.name?.trim()) return ElMessage.warning('名称必填')
  if (form.id) await deptUpdate(form.id, form)
  else await deptCreate(form)
  ElMessage.success('已保存')
  editDialog.value = false
  load()
}

onMounted(load)
</script>

<style scoped>
.node-ops { margin-left: 4px; color: var(--mfp-color-text-tertiary); cursor: pointer; }
.node-ops:hover { color: var(--mfp-color-primary); }
</style>
