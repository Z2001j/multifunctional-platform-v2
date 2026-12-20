<template>
  <div class="page-card">
    <el-tabs v-model="tab" @tab-change="onTabChange">
      <!-- 角色管理 -->
      <el-tab-pane label="角色权限" name="role">
        <div class="toolbar">
          <el-button type="primary" size="small" @click="openRole()" v-if="can('sys:role:manage')">＋ 新增角色</el-button>
        </div>
        <el-table empty-text="暂无数据" :data="roles" size="small" stripe>
          <el-table-column prop="code" label="编码" width="130" />
          <el-table-column prop="name" label="名称" width="140" />
          <el-table-column prop="remark" label="说明" />
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'ENABLED' ? 'success' : 'info'">
                {{ row.status === 'ENABLED' ? '启用' : '停用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="180" fixed="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="openBindPerms(row)">绑定权限</el-button>
              <el-button text type="primary" size="small" @click="openBindUsers(row)">分配用户</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 权限管理 -->
      <el-tab-pane label="权限管理" name="perm">
        <div class="toolbar">
          <span class="muted">前端仅做展示控制，接口层以 @SaCheckPermission 注解二次鉴权</span>
          <el-button type="primary" size="small" @click="openPerm()" v-if="can('sys:perm:manage')">＋ 新增权限点</el-button>
        </div>
        <el-table empty-text="暂无数据" :data="permTreeRows" size="small" stripe>
          <el-table-column label="名称" min-width="180">
            <template #default="{ row }">{{ '　'.repeat(row._depth) }}{{ row.name }}</template>
          </el-table-column>
          <el-table-column label="类型" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="row.type === 'MENU' ? 'primary' : row.type === 'BUTTON' ? 'success' : 'info'">
                {{ typeLabel(row.type) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="编码"><template #default="{ row }"><span class="mono">{{ row.code }}</span></template></el-table-column>
          <el-table-column prop="path" label="路由" width="160" />
          <el-table-column prop="sortNo" label="排序" width="70" />
          <el-table-column label="状态" width="80">
            <template #default="{ row }">{{ row.status === 'ENABLED' ? '启用' : '停用' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="80" fixed="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="openPerm(row)" v-if="can('sys:perm:manage')">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 群组管理（菜单 /sys/group 指向此 tab） -->
      <el-tab-pane label="群组管理" name="group">
        <div class="toolbar">
          <span class="muted u-text-sm">群组用于流程处理人、问卷发送按范围圈选（手动圈选 / 规则圈选）</span>
          <el-button type="primary" size="small" @click="openGroup()" v-if="can('sys:group:manage')">＋ 新增群组</el-button>
        </div>
        <el-table empty-text="暂无数据" :data="groups" size="small" stripe>
          <el-table-column prop="name" label="群组名称" min-width="160" />
          <el-table-column prop="code" label="编码" width="150">
            <template #default="{ row }"><span class="mono">{{ row.code }}</span></template>
          </el-table-column>
          <el-table-column label="类型" width="110">
            <template #default="{ row }">
              <el-tag size="small" :type="row.type === 'RULE' ? 'warning' : 'primary'">
                {{ row.type === 'RULE' ? '规则圈选' : '手动圈选' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="规则表达式" min-width="180">
            <template #default="{ row }">
              <span v-if="row.type === 'RULE'" class="mono">{{ ruleLabel(row.ruleExpr) }}</span>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="成员数" width="90">
            <template #default="{ row }">{{ groupCounts[row.id] ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="负责人" width="140">
            <template #default="{ row }">{{ names.of(row.ownerId) || '—' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'ENABLED' ? 'success' : 'info'">
                {{ row.status === 'ENABLED' ? '启用' : '停用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="80" fixed="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="openGroup(row)" v-if="can('sys:group:manage')">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 字典管理：切换类型时右侧字典项必须重新加载，否则保存会把上一类型的项写进当前类型 -->
      <el-tab-pane label="字典管理" name="dict">
        <div class="u-flex u-gap-14px">
          <el-table empty-text="暂无数据" :data="dictTypeList" size="small" class="u-flex-1" highlight-current-row
                    @current-change="selectDictType">
            <el-table-column prop="code" label="类型编码" width="150" />
            <el-table-column prop="name" label="名称" />
          </el-table>
          <div class="u-flex-1-2">
            <template v-if="dictTypeCode">
              <el-table empty-text="暂无数据" :data="dictItemList" size="small">
                <el-table-column label="标签"><template #default="{ row }"><el-input v-model="row.label" size="small" /></template></el-table-column>
                <el-table-column label="值"><template #default="{ row }"><el-input v-model="row.value" size="small" /></template></el-table-column>
                <el-table-column label="" width="60">
                  <template #default="{ row, $index }"><el-button text type="danger" size="small" @click="dictItemList.splice($index, 1)"><AppIcon name="Close" /></el-button></template>
                </el-table-column>
              </el-table>
              <el-button size="small" class="u-mt-2" @click="dictItemList.push({ label: '', value: '', sortNo: dictItemList.length + 1 })">＋ 添加项</el-button>
              <el-button size="small" type="primary" class="u-mt-2" @click="saveDict" v-if="can('sys:dict:manage')">保存字典项</el-button>
            </template>
            <div v-else class="muted">请在左侧选择字典类型</div>
          </div>
        </div>
      </el-tab-pane>

      <!-- 消息模板 -->
      <el-tab-pane label="消息模板" name="tpl">
        <el-table empty-text="暂无数据" :data="tplListData" size="small" stripe>
          <el-table-column label="编码" width="150"><template #default="{ row }"><span class="mono">{{ row.code }}</span></template></el-table-column>
          <el-table-column prop="name" label="名称" width="130" />
          <el-table-column label="渠道" width="90">
            <template #default="{ row }"><el-tag size="small">{{ row.channel === 'INBOX' ? '站内信' : row.channel }}</el-tag></template>
          </el-table-column>
          <el-table-column label="内容">
            <template #default="{ row }"><span class="u-text-sm">{{ row.content }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="90" fixed="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="openTpl(row)" v-if="can('sys:template:manage')">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 操作日志 -->
      <el-tab-pane label="操作日志" name="log">
        <el-table empty-text="暂无数据" :data="logs" size="small" stripe v-loading="logLoading">
          <el-table-column prop="createdAt" label="时间" width="170" :formatter="dateTimeFormatter" />
          <el-table-column label="操作人" min-width="140">
            <template #default="{ row }">{{ names.of(row.empId) || '—' }}</template>
          </el-table-column>
          <el-table-column prop="module" label="模块" width="110" />
          <el-table-column prop="action" label="动作" min-width="130" />
          <el-table-column prop="bizKey" label="对象" min-width="140" show-overflow-tooltip />
          <el-table-column label="结果" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.success ? 'success' : 'danger'">{{ row.success ? '成功' : '失败' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="ip" label="IP" width="130" />
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 角色编辑 -->
    <el-dialog v-model="roleDialog" title="角色" width="460">
      <el-form label-width="80px">
        <el-form-item label="编码"><el-input v-model="roleForm.code" :disabled="!!roleForm.id" /></el-form-item>
        <el-form-item label="名称"><el-input v-model="roleForm.name" /></el-form-item>
        <el-form-item label="说明"><el-input v-model="roleForm.remark" /></el-form-item>
      </el-form>
      <template #footer><el-button type="primary" @click="saveRole">保存</el-button></template>
    </el-dialog>

    <!-- 绑定权限：树数据在 openBindPerms 里加载完才打开弹窗，关闭即销毁，保证每次打开都按最新权限回显 -->
    <el-dialog v-model="permDialog" :title="`绑定权限 · ${bindRole?.name}`" width="520" destroy-on-close>
      <el-tree ref="permTreeRef" :data="permTreeData" show-checkbox node-key="id" default-expand-all
               :default-checked-keys="checkedPerms" :props="{ label: 'name' }" />
      <template #footer><el-button type="primary" @click="saveRolePerms">保存绑定</el-button></template>
    </el-dialog>

    <!-- 分配用户 -->
    <el-dialog v-model="userDialog" :title="`分配用户 · ${bindRole?.name}`" width="520" destroy-on-close>
      <el-select v-model="userIds" multiple filterable remote :remote-method="searchEmp" class="u-w-full" placeholder="搜索姓名/工号后多选">
        <el-option v-for="e in empOptions" :key="e.id" :label="e.longNo ? `${e.name}（${e.longNo}）` : e.name" :value="e.id" />
      </el-select>
      <template #footer><el-button type="primary" @click="saveRoleUsers">保存分配</el-button></template>
    </el-dialog>

    <!-- 权限点编辑 -->
    <el-dialog v-model="permEditDialog" :title="permForm.id ? '编辑权限点' : '新增权限点'" width="520" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="名称" required><el-input v-model="permForm.name" /></el-form-item>
        <el-form-item label="编码" required><el-input v-model="permForm.code" placeholder="如 emp:create / menu:org" /></el-form-item>
        <el-form-item label="类型">
          <el-radio-group v-model="permForm.type">
            <el-radio-button value="MENU">菜单</el-radio-button>
            <el-radio-button value="BUTTON">按钮</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="上级权限">
          <el-tree-select v-model="permForm.parentId" :data="permParentOptions" class="u-w-full" check-strictly
                          default-expand-all clearable node-key="id" :props="{ label: 'name', value: 'id', children: 'children' }" />
        </el-form-item>
        <el-form-item v-if="permForm.type === 'MENU'" label="路由"><el-input v-model="permForm.path" placeholder="如 /org/employee" /></el-form-item>
        <el-form-item label="排序"><el-input-number v-model="permForm.sortNo" :min="0" :max="999" /></el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="permForm.status" active-value="ENABLED" inactive-value="DISABLED" />
        </el-form-item>
      </el-form>
      <template #footer><el-button type="primary" @click="savePerm">保存</el-button></template>
    </el-dialog>

    <!-- 群组编辑 -->
    <el-dialog v-model="groupDialog" :title="groupForm.id ? '编辑群组' : '新增群组'" width="560" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="名称" required><el-input v-model="groupForm.name" /></el-form-item>
        <el-form-item label="编码" required><el-input v-model="groupForm.code" placeholder="如 FIN_TEAM" /></el-form-item>
        <el-form-item label="圈选方式">
          <el-radio-group v-model="groupForm.type">
            <el-radio-button value="MANUAL">手动圈选</el-radio-button>
            <el-radio-button value="RULE">规则圈选</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="groupForm.type === 'MANUAL'" label="成员">
          <el-select v-model="groupMemberIds" multiple filterable remote :remote-method="searchEmp" class="u-w-full" placeholder="搜索姓名/工号后多选">
            <el-option v-for="e in empOptions" :key="e.id" :label="e.longNo ? `${e.name}（${e.longNo}）` : e.name" :value="e.id" />
          </el-select>
        </el-form-item>
        <template v-else>
          <el-form-item label="部门">
            <el-tree-select v-model="groupForm.deptId" :data="deptOptions" class="u-w-full" check-strictly clearable
                            default-expand-all node-key="id" :props="{ label: 'name', children: 'children' }" />
          </el-form-item>
          <el-form-item label="含下级">
            <el-switch v-model="groupForm.includeChildren" />
          </el-form-item>
          <el-form-item label="岗位">
            <el-select v-model="groupForm.positionId" class="u-w-full" clearable placeholder="不限岗位">
              <el-option v-for="p in positionOptions" :key="p.id" :label="p.name" :value="p.id" />
            </el-select>
          </el-form-item>
          <div class="muted u-ml-90px">部门与岗位都不选表示全员</div>
        </template>
        <el-form-item label="状态">
          <el-switch v-model="groupForm.status" active-value="ENABLED" inactive-value="DISABLED" />
        </el-form-item>
      </el-form>
      <template #footer><el-button type="primary" @click="saveGroup">保存</el-button></template>
    </el-dialog>

    <!-- 模板编辑 -->
    <el-dialog v-model="tplDialog" title="编辑消息模板" width="560">
      <el-form label-width="80px">
        <el-form-item label="名称"><el-input v-model="tplForm.name" /></el-form-item>
        <el-form-item label="渠道">
          <el-select v-model="tplForm.channel">
            <el-option label="站内信" value="INBOX" /><el-option label="邮件（预留）" value="EMAIL" />
          </el-select>
        </el-form-item>
        <el-form-item label="内容">
          <el-input v-model="tplForm.content" type="textarea" :rows="4" />
          <div class="muted">可用变量：${title} ${nodeName} ${empId} ${instanceId} ${message} ${deadline}</div>
        </el-form-item>
      </el-form>
      <template #footer><el-button type="primary" @click="saveTpl">保存</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import AppIcon from '../../components/AppIcon.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  roleList, roleSave, roleUpdate, rolePerms, roleBindPerms, roleUsers, roleBindUsers,
  permList, permSave, permUpdate, dictTypes, dictItems, dictSaveItems,
  tplList, tplSave, opLogs, empSearch, empNames,
  groupList, groupMembers, groupSave, groupUpdate, groupResolve, deptTree, positions
} from '../../api'
import { useAuthStore } from '../../stores/auth'
import { useNamesStore } from '../../stores/names'
import { dateTimeFormatter } from '../../utils/format'

const authStore = useAuthStore()
const names = useNamesStore()
const can = (code: string) => authStore.hasPerm(code)

const route = useRoute()
const router = useRouter()

/** 菜单路径 → tab 名称（后端菜单 /sys/role 等 6 项） */
const PATH_TAB: Record<string, string> = {
  '/sys/role': 'role',
  '/sys/permission': 'perm',
  '/sys/group': 'group',
  '/sys/dict': 'dict',
  '/sys/template': 'tpl',
  '/sys/log': 'log',
}
/** tab 名称 → 菜单路径（tab 切换时同步地址栏） */
const TAB_PATH: Record<string, string> = {
  role: '/sys/role', perm: '/sys/permission', group: '/sys/group',
  dict: '/sys/dict', tpl: '/sys/template', log: '/sys/log',
}
const tabFromPath = (p: string) => PATH_TAB[p] || 'role'

const tab = ref(tabFromPath(route.path))

/** 点击菜单切换路径（组件被复用）时同步 tab 并重新加载 */
watch(() => route.path, (p) => {
  const next = tabFromPath(p)
  if (next !== tab.value) {
    tab.value = next
    load()
  }
})

/** 点击 tab 时把地址栏同步成对应菜单路径，保证刷新后仍停在当前 tab */
const onTabChange = (name: any) => {
  const path = TAB_PATH[String(name)]
  if (path && route.path !== path) router.replace(path)
  load()
}

const typeLabel = (type: string) => ({ MENU: '菜单', BUTTON: '按钮' } as Record<string, string>)[type] || type

const groups = ref<any[]>([])
const groupCounts = ref<Record<string, number>>({})
const roles = ref<any[]>([])
const roleDialog = ref(false)
const roleForm = reactive<any>({})
const permDialog = ref(false)
const userDialog = ref(false)
const bindRole = ref<any>(null)
const permTreeData = ref<any[]>([])
const checkedPerms = ref<any[]>([])
const userIds = ref<string[]>([])
const empOptions = ref<any[]>([])
const permTreeRows = ref<any[]>([])
const permEditDialog = ref(false)
const permForm = reactive<any>({})
const dictTypeList = ref<any[]>([])
const dictItemList = ref<any[]>([])
const dictTypeCode = ref('')
const tplListData = ref<any[]>([])
const tplDialog = ref(false)
const tplForm = reactive<any>({})
const logs = ref<any[]>([])
const logLoading = ref(false)
const groupDialog = ref(false)
const groupForm = reactive<any>({})
const groupMemberIds = ref<string[]>([])
/** 编辑时保留原负责人，新建时取当前登录人 */
let groupOwner: string | null = null
const deptOptions = ref<any[]>([])
const positionOptions = ref<any[]>([])

/** 把人员搜索结果统一成 { id, name, longNo }（接口返回的是 empId） */
const toOption = (e: any, fallbackId?: string) => ({ id: e.empId ?? e.id ?? fallbackId, name: e.name || fallbackId, longNo: e.longNo || '' })

/** 已选中的人先补成选项，否则下拉标签只能显示平台人员 ID */
const loadUserOptions = async (ids: string[]) => {
  if (!ids.length) return
  const nameMap: any = await empNames(ids)
  empOptions.value = ids.map(id => ({ id, name: nameMap[id] || id, longNo: '' }))
}

const searchEmp = async (kw: string) => {
  if (!kw) return
  const list: any[] = await empSearch(kw) as any
  // 保留仍处于选中状态的旧选项，避免被搜索结果覆盖后标签退化成 ID
  const keep = empOptions.value.filter(o => userIds.value.includes(o.id) || groupMemberIds.value.includes(o.id))
  empOptions.value = [...keep, ...list.map(e => toOption(e)).filter(o => !keep.some(k => k.id === o.id))]
}

/** 任意层级构树，同层按 sortNo 排序 */
const buildPermTree = (list: any[]): any[] => {
  const byParent = new Map<number, any[]>()
  list.forEach(p => {
    const key = p.parentId ?? 0
    byParent.set(key, [...(byParent.get(key) || []), p])
  })
  const build = (parentKey: number): any[] => (byParent.get(parentKey) || [])
    .sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0))
    .map(p => ({ ...p, children: build(p.id) }))
  return build(0)
}
/** 拍平给表格用；行上不能再带 children，否则 el-table 会按树形再渲染一遍，行数翻倍 */
const flattenPerm = (list: any[], depth = 0, out: any[] = []) => {
  for (const { children, ...row } of list) {
    out.push({ ...row, _depth: depth })
    if (children?.length) flattenPerm(children, depth + 1, out)
  }
  return out
}
/** 权限树里某节点的全部直接子节点 id */
const childIdsOf = (id: number, tree = permTreeData.value): number[] => {
  for (const node of tree) {
    if (node.id === id) return (node.children || []).map((c: any) => c.id)
    const hit = childIdsOf(id, node.children || [])
    if (hit.length) return hit
  }
  return []
}
/** 编辑权限点时，上级选项里去掉自己及其子孙，避免选成环 */
const permParentOptions = computed(() => {
  const strip = (tree: any[]): any[] => tree
    .filter(node => node.id !== permForm.id)
    .map(node => ({ ...node, children: strip(node.children || []) }))
  return [{ id: 0, name: '顶级（无上级）', children: strip(permTreeData.value) }]
})

const ruleLabel = (expr: string) => {
  if (!expr) return '全员'
  try {
    const rule = JSON.parse(expr)
    const parts: string[] = []
    if (rule.deptId) parts.push(`部门 #${rule.deptId}${rule.includeChildren ? '（含下级）' : ''}`)
    if (rule.positionId) parts.push(`岗位 #${rule.positionId}`)
    return parts.join(' + ') || '全员'
  } catch {
    return expr
  }
}

const load = async () => {
  if (tab.value === 'role') roles.value = await roleList() as any
  else if (tab.value === 'perm') {
    const list: any[] = await permList() as any
    permTreeData.value = buildPermTree(list)
    permTreeRows.value = flattenPerm(permTreeData.value)
  } else if (tab.value === 'group') {
    groups.value = await groupList() as any
    await names.ensure(groups.value.map(g => g.ownerId))
    // 群组数量很少，逐个解析成员数（规则群组实时圈选）
    const counts: Record<string, number> = {}
    await Promise.all(groups.value.map(async g => {
      try { counts[g.id] = ((await groupResolve(g.id)) as any[] || []).length } catch { counts[g.id] = 0 }
    }))
    groupCounts.value = counts
  } else if (tab.value === 'dict') {
    dictTypeList.value = await dictTypes() as any
    const codes = dictTypeList.value.map(t => t.code)
    if (!codes.includes(dictTypeCode.value)) dictTypeCode.value = codes[0] || ''
    await loadDictItems()
  } else if (tab.value === 'tpl') tplListData.value = await tplList() as any
  else if (tab.value === 'log') {
    logLoading.value = true
    try {
      logs.value = await opLogs({ limit: 100 }) as any
      await names.ensure(logs.value.map(l => l.empId))
    } finally { logLoading.value = false }
  }
}

const openRole = (row?: any) => {
  Object.assign(roleForm, row || { code: '', name: '', remark: '' })
  roleDialog.value = true
}
const saveRole = async () => {
  if (roleForm.id) await roleUpdate(roleForm.id, roleForm)
  else await roleSave(roleForm)
  ElMessage.success('已保存')
  roleDialog.value = false
  load()
}
const openBindPerms = async (row: any) => {
  bindRole.value = row
  // 权限树每次打开都重新拉取，且先加载完再开弹窗：
  // 之前树只在「权限管理」页签加载，首次打开是空树，此时点保存会把该角色权限全部清空
  const list: any[] = await permList() as any
  permTreeData.value = buildPermTree(list)
  const bound: number[] = await rolePerms(row.id) as any
  // 只勾叶子：勾了父节点会连带勾上它的全部子权限
  checkedPerms.value = bound.filter(id => !childIdsOf(id).length)
  permDialog.value = true
}
const saveRolePerms = async () => {
  if (!permTreeData.value.length) return ElMessage.error('权限点未加载，不能保存')
  const tree = permTreeRef.value
  // 半选的父节点（菜单）也要保留：只要勾了任意子权限，菜单本身必须有权
  const ids = [...tree.getCheckedKeys(), ...tree.getHalfCheckedKeys()]
  await roleBindPerms(bindRole.value.id, ids)
  ElMessage.success('权限已绑定')
  permDialog.value = false
}
const openBindUsers = async (row: any) => {
  bindRole.value = row
  userIds.value = await roleUsers(row.id) as any
  empOptions.value = []
  await loadUserOptions(userIds.value)
  userDialog.value = true
}
const saveRoleUsers = async () => {
  await roleBindUsers(bindRole.value.id, userIds.value)
  ElMessage.success('用户已分配')
  userDialog.value = false
}
const openPerm = (row?: any) => {
  Object.assign(permForm, row
    ? { id: row.id, parentId: row.parentId ?? 0, type: row.type, code: row.code, name: row.name, path: row.path || '', sortNo: row.sortNo ?? 0, status: row.status || 'ENABLED' }
    : { id: null, parentId: 0, type: 'BUTTON', code: '', name: '', path: '', sortNo: 0, status: 'ENABLED' })
  permEditDialog.value = true
}
const savePerm = async () => {
  if (!permForm.name?.trim() || !permForm.code?.trim()) return ElMessage.warning('权限名称与编码必填')
  const payload = {
    parentId: permForm.parentId ?? 0, type: permForm.type,
    code: permForm.code.trim(), name: permForm.name.trim(),
    path: permForm.type === 'MENU' ? (permForm.path || null) : null,
    sortNo: Number(permForm.sortNo) || 0, status: permForm.status || 'ENABLED'
  }
  if (permForm.id) await permUpdate(permForm.id, payload)
  else await permSave(payload)
  ElMessage.success('权限点已保存')
  permEditDialog.value = false
  load()
}

const openGroup = async (row?: any) => {
  if (!deptOptions.value.length) {
    deptOptions.value = await deptTree() as any
    positionOptions.value = await positions() as any
  }
  let rule: any = {}
  if (row) {
    try { rule = row.ruleExpr ? JSON.parse(row.ruleExpr) : {} } catch { rule = {} }
  }
  groupOwner = row?.ownerId || null
  Object.assign(groupForm, row
    ? { id: row.id, name: row.name, code: row.code, type: row.type, status: row.status || 'ENABLED',
        deptId: rule.deptId ?? null, positionId: rule.positionId ?? null, includeChildren: !!rule.includeChildren }
    : { id: null, name: '', code: '', type: 'MANUAL', status: 'ENABLED', deptId: null, positionId: null, includeChildren: false })
  groupMemberIds.value = row && row.type !== 'RULE' ? ((await groupMembers(row.id)) as any) : []
  empOptions.value = []
  await loadUserOptions(groupMemberIds.value)
  groupDialog.value = true
}
const saveGroup = async () => {
  if (!groupForm.name?.trim()) return ElMessage.warning('群组名称必填')
  if (!groupForm.code?.trim()) return ElMessage.warning('群组编码必填')
  const ruleExpr = groupForm.type === 'RULE'
    ? JSON.stringify({ deptId: groupForm.deptId ?? null, positionId: groupForm.positionId ?? null, includeChildren: !!groupForm.includeChildren })
    : null
  const group = {
    name: groupForm.name.trim(), code: groupForm.code.trim(), type: groupForm.type,
    status: groupForm.status, ruleExpr, ownerId: groupOwner || authStore.me?.empId
  }
  const empIds = groupForm.type === 'MANUAL' ? groupMemberIds.value : []
  if (groupForm.id) await groupUpdate(groupForm.id, group, empIds)
  else await groupSave(group, empIds)
  ElMessage.success('群组已保存')
  groupDialog.value = false
  load()
}

const selectDictType = async (row: any) => {
  if (!row || row.code === dictTypeCode.value) return
  dictTypeCode.value = row.code
  await loadDictItems()
}
const loadDictItems = async () => {
  dictItemList.value = dictTypeCode.value ? ((await dictItems(dictTypeCode.value)) as any) : []
}
const saveDict = async () => {
  await dictSaveItems(dictTypeCode.value, dictItemList.value)
  ElMessage.success('字典项已保存')
}
const openTpl = (row: any) => { Object.assign(tplForm, row); tplDialog.value = true }
const saveTpl = async () => {
  await tplSave(tplForm)
  ElMessage.success('模板已保存')
  tplDialog.value = false
  load()
}

const permTreeRef = ref()

onMounted(load)
</script>
