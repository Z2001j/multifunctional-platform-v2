<template>
  <div class="page-card">
    <div class="toolbar">
      <div class="u-flex u-gap-10px u-flex-wrap">
        <el-input v-model="query.keyword" placeholder="表单名称 / 标识" class="u-w-180px" clearable />
        <el-select v-model="query.status" placeholder="最新版本状态" class="u-w-140px" clearable>
          <el-option label="草稿" value="DRAFT" />
          <el-option label="已发布" value="PUBLISHED" />
        </el-select>
        <el-button type="primary" @click="load">查询</el-button>
      </div>
      <el-button type="primary" v-if="can('wf:form:manage')" @click="goCreate">＋ 新建表单</el-button>
    </div>

    <el-table empty-text="暂无表单" :data="filteredRows" v-loading="loading" stripe>
      <el-table-column prop="name" label="表单名称" min-width="140" />
      <el-table-column label="标识" min-width="130">
        <template #default="{ row }"><span class="mono">{{ row.formKey }}</span></template>
      </el-table-column>
      <el-table-column label="最新版本" width="130">
        <template #default="{ row }">
          <span>v{{ row.latestVersion }}</span>
          <el-tag size="small" :type="row.latestStatus === 'PUBLISHED' ? 'success' : 'warning'" class="u-ml-2">
            {{ row.latestStatus === 'PUBLISHED' ? '已发布' : '草稿' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="已发布版本" width="110">
        <template #default="{ row }">{{ row.publishedVersion ? 'v' + row.publishedVersion : '—' }}</template>
      </el-table-column>
      <el-table-column prop="versionCount" label="版本数" width="80" />
      <el-table-column label="引用流程" width="150">
        <template #default="{ row }">
          <template v-if="row.usages && row.usages.length">
            <el-button text size="small" @click="openUsages(row)">{{ row.usages.length }} 个流程</el-button>
            <el-tag v-if="upgradableCount(row) > 0" size="small" type="warning" class="u-ml-1">
              可升级 {{ upgradableCount(row) }}
            </el-tag>
          </template>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="320" fixed="right">
        <template #default="{ row }">
          <el-button text type="primary" size="small" @click="goDesign(row.latestId)">设计</el-button>
          <el-button text size="small" @click="openVersions(row)">版本</el-button>
          <el-button text size="small" @click="openPreview(row)">预览</el-button>
          <el-button
            text type="success" size="small"
            v-if="row.latestStatus === 'DRAFT' && can('wf:form:manage')"
            @click="doPublish(row)"
          >发布</el-button>
          <el-button
            text type="danger" size="small"
            v-if="can('wf:form:manage')"
            @click="doDeleteGroup(row)"
          >删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 版本历史 -->
    <el-dialog v-model="versionDialog" :title="`版本历史 · ${versionTarget?.name || ''}`" width="720" destroy-on-close>
      <el-table :data="versions" size="small" stripe>
        <el-table-column label="版本" width="80"><template #default="{ row }">v{{ row.version }}</template></el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'PUBLISHED' ? 'success' : 'warning'">
              {{ row.status === 'PUBLISHED' ? '已发布' : '草稿' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170" :formatter="dateTimeFormatter" />
        <el-table-column label="操作">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="goDesign(row.id)">设计</el-button>
            <el-button text size="small" v-if="can('wf:form:manage')" @click="doCopyVersion(row)">基于此版本新建草稿</el-button>
            <el-button text type="danger" size="small" v-if="can('wf:form:manage')" @click="doDeleteVersion(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 引用流程 / 升级绑定 -->
    <el-dialog v-model="usageDialog" :title="`引用流程 · ${usageTarget?.name || ''}`" width="780" destroy-on-close>
      <el-alert
        v-if="upgradableCount(usageTarget) > 0"
        type="warning" :closable="false" class="u-mb-3"
        :title="`该表单已有更新的发布版本 v${usageTarget?.publishedVersion}，可将下列流程的绑定升级到新版本（在途实例仍使用发起时的表单版本）。`"
      />
      <el-table :data="usageTarget?.usages || []" size="small" stripe>
        <el-table-column prop="name" label="流程名称" min-width="130" />
        <el-table-column label="流程标识" min-width="120">
          <template #default="{ row }"><span class="mono">{{ row.procKey }}</span></template>
        </el-table-column>
        <el-table-column label="流程版本" width="90"><template #default="{ row }">v{{ row.defVersion }}</template></el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.defStatus === 'PUBLISHED' ? 'success' : 'warning'">
              {{ row.defStatus === 'PUBLISHED' ? '已发布' : '草稿' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="绑定表单版本" width="110">
          <template #default="{ row }">v{{ row.formVersion }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130">
          <template #default="{ row }">
            <el-button
              v-if="row.upgradable && can('wf:form:manage')"
              text type="primary" size="small"
              @click="doUpgrade(row)"
            >升级绑定</el-button>
            <span v-else class="muted">已是最新</span>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 预览 -->
    <el-dialog v-model="previewDialog" :title="`表单预览 · ${previewTitle}`" width="860" destroy-on-close>
      <el-form label-width="110px">
        <FormRenderer
          :schema="previewSchema"
          :model-value="previewModel"
          mode="readonly"
          empty-text="该表单暂无可预览字段"
        />
      </el-form>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { formOverview, formVersions, formPublish, formCopy, formDelete, formDeleteGroup, formDetail, defBindForm } from '../../api'
import { useAuthStore } from '../../stores/auth'
import { dateTimeFormatter, safeJsonParse } from '../../utils/format'
import FormRenderer from '../../components/FormRenderer.vue'

const authStore = useAuthStore()
const can = (code: string) => authStore.hasPerm(code)
const router = useRouter()

const query = reactive({ keyword: '', status: '' })
const rows = ref<any[]>([])
const loading = ref(false)

const versionDialog = ref(false)
const versionTarget = ref<any>(null)
const versions = ref<any[]>([])

const usageDialog = ref(false)
const usageTarget = ref<any>(null)

const previewDialog = ref(false)
const previewTitle = ref('')
const previewSchema = ref<any>({})
const previewModel = reactive<Record<string, any>>({})

const filteredRows = computed(() => {
  const kw = query.keyword.trim().toLowerCase()
  return rows.value.filter(r => {
    if (query.status && r.latestStatus !== query.status) return false
    if (kw && !`${r.name || ''}`.toLowerCase().includes(kw) && !`${r.formKey || ''}`.toLowerCase().includes(kw)) return false
    return true
  })
})

const upgradableCount = (row: any) => (row?.usages || []).filter((u: any) => u.upgradable).length

const load = async () => {
  loading.value = true
  try {
    rows.value = await formOverview() as any
  } finally {
    loading.value = false
  }
}

const goCreate = () => router.push('/wf/form-designer')
const goDesign = (id: any) => router.push(`/wf/form-designer/${id}`)

const doPublish = async (row: any) => {
  await ElMessageBox.confirm(`发布表单「${row.name}」v${row.latestVersion}？发布后该版本只读，修改将生成新版本草稿。`, '发布表单', { type: 'info' })
  await formPublish(row.latestId)
  ElMessage.success('已发布')
  await load()
}

const openVersions = async (row: any) => {
  versionTarget.value = row
  versions.value = await formVersions(row.formKey) as any
  versionDialog.value = true
}

const doCopyVersion = async (v: any) => {
  const created: any = await formCopy(v.id)
  ElMessage.success(`已基于 v${v.version} 创建草稿 v${created.version}`)
  versionDialog.value = false
  await load()
  router.push(`/wf/form-designer/${created.id}`)
}

const doDeleteVersion = async (v: any) => {
  try {
    await ElMessageBox.confirm(
      `确认删除表单「${versionTarget.value?.name || ''}」v${v.version}${v.status === 'PUBLISHED' ? '（已发布版本）' : ''}？此操作不可恢复。`,
      '删除表单版本', { type: 'warning', confirmButtonText: '删除' }
    )
  } catch { return }
  await formDelete(v.id)
  ElMessage.success('已删除该版本')
  versions.value = await formVersions(versionTarget.value.formKey) as any
  await load()
}

const doDeleteGroup = async (row: any) => {
  try {
    await ElMessageBox.confirm(
      `确认删除表单「${row.name}」及其全部 ${row.versionCount} 个版本？此操作不可恢复。若已被流程绑定或存在表单数据，将无法删除。`,
      '删除表单', { type: 'warning', confirmButtonText: '删除' }
    )
  } catch { return }
  await formDeleteGroup(row.formKey)
  ElMessage.success('已删除表单及全部版本')
  await load()
}

const openUsages = (row: any) => {
  usageTarget.value = row
  usageDialog.value = true
}

const doUpgrade = async (usage: any) => {
  const target = usageTarget.value
  await ElMessageBox.confirm(
    `将流程「${usage.name}」的表单绑定升级到 v${target.publishedVersion}？在途实例仍使用发起时的表单版本。`,
    '升级表单绑定', { type: 'warning' }
  )
  await defBindForm(usage.definitionId, target.publishedId)
  ElMessage.success('已升级绑定')
  await load()
  usageTarget.value = rows.value.find(r => r.formKey === target.formKey) || target
}

const openPreview = async (row: any) => {
  const id = row.publishedId || row.latestId
  const data: any = await formDetail(id)
  previewTitle.value = `${data.name} v${data.version}`
  previewSchema.value = safeJsonParse<any>(data.schemaJson, {})
  Object.keys(previewModel).forEach(k => delete previewModel[k])
  const fields = Array.isArray(previewSchema.value?.fields) ? previewSchema.value.fields : []
  for (const f of fields) {
    if (!f?.key) continue
    previewModel[f.key] = f.defaultValue !== undefined && f.defaultValue !== null
      ? f.defaultValue
      : (f.type === 'CHECKBOX' ? [] : '')
  }
  previewDialog.value = true
}

onMounted(load)
</script>
