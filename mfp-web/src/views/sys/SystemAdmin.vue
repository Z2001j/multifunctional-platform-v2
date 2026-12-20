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
            <template #default="{ row }"><el-tag size="small" :type="row.status === 'ENABLED' ? 'success' : 'info'">{{ row.status }}</el-tag></template>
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
        <el-table empty-text="暂无数据" :data="permTreeRows" size="small" row-key="id" default-expand-all>
          <el-table-column label="名称" min-width="180"><template #default="{ row }">{{ row._depth ? '　'.repeat(row._depth) : '' }}{{ row.name }}</template></el-table-column>
          <el-table-column label="类型" width="90">
            <template #default="{ row }"><el-tag size="small" :type="row.type === 'MENU' ? 'primary' : row.type === 'BUTTON' ? 'success' : 'info'">{{ row.type }}</el-tag></template>
          </el-table-column>
          <el-table-column label="编码"><template #default="{ row }"><span class="mono">{{ row.code }}</span></template></el-table-column>
          <el-table-column prop="path" label="路由" width="160" />
        </el-table>
      </el-tab-pane>

      <!-- 字典 -->
      <!-- 群组管理（菜单 /sys/group 指向此 tab） -->
      <el-tab-pane label="群组管理" name="group">
        <div class="toolbar">
          <span class="muted u-text-sm">群组用于流程处理人按范围圈选（手动圈选 / 规则圈选）</span>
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
          <el-table-column prop="ruleExpr" label="规则表达式" min-width="180">
            <template #default="{ row }">
              <span v-if="row.type === 'RULE'" class="mono">{{ row.ruleExpr || '—' }}</span>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column prop="ownerId" label="负责人" width="140" />
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'ENABLED' ? 'success' : 'info'">
                {{ row.status === 'ENABLED' ? '启用' : '停用' }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="字典管理" name="dict">
        <div  class="u-flex u-gap-14px">
          <el-table empty-text="暂无数据" :data="dictTypeList" size="small"  class="u-flex-1" highlight-current-row @current-change="row => dictTypeCode = row?.code">
            <el-table-column prop="code" label="类型编码" width="150" />
            <el-table-column prop="name" label="名称" />
          </el-table>
          <div  class="u-flex-1-2">
            <el-table empty-text="暂无数据" :data="dictItemList" size="small" v-if="dictTypeCode">
              <el-table-column label="标签"><template #default="{ row }"><el-input v-model="row.label" size="small" /></template></el-table-column>
              <el-table-column label="值"><template #default="{ row }"><el-input v-model="row.value" size="small" /></template></el-table-column>
              <el-table-column label="" width="60">
                <template #default="{ row, $index }"><el-button text type="danger" size="small" @click="dictItemList.splice($index, 1)"><AppIcon name="Close" /></el-button></template>
              </el-table-column>
            </el-table>
            <el-button size="small"  class="u-mt-2" @click="dictItemList.push({ label: '', value: '', sortNo: dictItemList.length + 1 })">＋ 添加项</el-button>
            <el-button size="small" type="primary"  class="u-mt-2" @click="saveDict" v-if="dictTypeCode && can('sys:dict:manage')">保存字典项</el-button>
          </div>
        </div>
      </el-tab-pane>

      <!-- 消息模板 -->
      <el-tab-pane label="消息模板" name="tpl">
        <el-table empty-text="暂无数据" :data="tplListData" size="small" stripe>
          <el-table-column label="编码" width="150"><template #default="{ row }"><span class="mono">{{ row.code }}</span></template></el-table-column>
          <el-table-column prop="name" label="名称" width="130" />
          <el-table-column label="渠道" width="90">
            <template #default="{ row }"><el-tag size="small">{{ row.channel }}</el-tag></template>
          </el-table-column>
          <el-table-column label="内容">
            <template #default="{ row }"><span  class="u-text-sm">{{ row.content }}</span></template>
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
          <el-table-column prop="createdAt" label="时间" width="160" :formatter="dateTimeFormatter" />
          <el-table-column prop="empId" label="操作人" width="130" />
          <el-table-column prop="module" label="模块" width="110" />
          <el-table-column prop="action" label="动作" width="130" />
          <el-table-column prop="bizKey" label="对象" width="140" />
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

    <!-- 绑定权限 -->
    <el-dialog v-model="permDialog" :title="`绑定权限 · ${bindRole?.name}`" width="520">
      <el-tree ref="permTreeRef" :data="permTreeData" show-checkbox node-key="id" default-expand-all
               :default-checked-keys="checkedPerms" :props="{ label: 'name' }" />
      <template #footer><el-button type="primary" @click="saveRolePerms">保存绑定</el-button></template>
    </el-dialog>

    <!-- 分配用户 -->
    <el-dialog v-model="userDialog" :title="`分配用户 · ${bindRole?.name}`" width="520">
      <el-select v-model="userIds" multiple filterable remote :remote-method="searchEmp"  class="u-w-full" placeholder="搜索姓名/工号后多选">
        <el-option v-for="e in empOptions" :key="e.id" :label="`${e.name}（${e.longNo}）`" :value="e.id" />
      </el-select>
      <template #footer><el-button type="primary" @click="saveRoleUsers">保存分配</el-button></template>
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
  tplList, tplSave, opLogs, empSearch, groupList
} from '../../api'
import { useAuthStore } from '../../stores/auth'
import { dateTimeFormatter } from '../../utils/format'

const authStore = useAuthStore()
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

const groups = ref<any[]>([])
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

const permTreeDataComputed = computed(() => permTreeData.value)

const searchEmp = async (kw: string) => {
  if (!kw) return
  empOptions.value = await empSearch(kw) as any
}

const buildPermTree = (list: any[]) => {
  const roots = list.filter(p => p.parentId === 0).sort((a, b) => a.sortNo - b.sortNo)
  return roots.map(r => ({
    ...r,
    children: list.filter(p => p.parentId === r.id).map(c => ({
      ...c,
      children: list.filter(p => p.parentId === c.id).map(g => ({ ...g }))
    }))
  }))
}
const flattenPerm = (list: any[], depth = 0, out: any[] = []) => {
  for (const p of list) {
    out.push({ ...p, _depth: depth })
    if (p.children?.length) flattenPerm(p.children, depth + 1, out)
  }
  return out
}

const load = async () => {
  if (tab.value === 'role') roles.value = await roleList() as any
  else if (tab.value === 'perm') {
    const list: any[] = await permList() as any
    permTreeRows.value = flattenPerm(buildPermTree(list))
    permTreeData.value = buildPermTree(list)
  } else if (tab.value === 'group') {
    groups.value = await groupList() as any
  } else if (tab.value === 'dict') {
    dictTypeList.value = await dictTypes() as any
    if (!dictTypeCode.value && dictTypeList.value.length) {
      dictTypeCode.value = dictTypeList.value[0].code
      dictItemList.value = await dictItems(dictTypeCode.value) as any
    }
  } else if (tab.value === 'tpl') tplListData.value = await tplList() as any
  else if (tab.value === 'log') {
    logLoading.value = true
    try { logs.value = await opLogs({ limit: 100 }) as any } finally { logLoading.value = false }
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
  checkedPerms.value = await rolePerms(row.id) as any
  permDialog.value = true
}
const saveRolePerms = async () => {
  const tree: any = (document.querySelector('.perm-tree') as any)
  // el-tree 实例获取：通过 ref
  const ids = permTreeRef.value?.getCheckedKeys() || []
  await roleBindPerms(bindRole.value.id, ids)
  ElMessage.success('权限已绑定')
  permDialog.value = false
}
const openBindUsers = async (row: any) => {
  bindRole.value = row
  userIds.value = await roleUsers(row.id) as any
  userDialog.value = true
}
const saveRoleUsers = async () => {
  await roleBindUsers(bindRole.value.id, userIds.value)
  ElMessage.success('用户已分配')
  userDialog.value = false
}
const openPerm = (row?: any) => {
  Object.assign(permForm, row || { parentId: 0, type: 'BUTTON', code: '', name: '', sortNo: 0 })
  permEditDialog.value = true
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
