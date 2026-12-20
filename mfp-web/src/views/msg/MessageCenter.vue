<template>
  <div class="page-card">
    <div class="toolbar">
      <el-tabs v-model="filter"  class="u-flex-1" @tab-change="load">
        <el-tab-pane label="全部" name="all" />
        <el-tab-pane label="未读" name="unread" />
      </el-tabs>
      <el-button size="small" @click="readAll">全部已读</el-button>
    </div>
    <el-table empty-text="暂无数据" :data="rows" v-loading="loading" stripe>
      <el-table-column label="" width="50">
        <template #default="{ row }"><span v-if="!row.read" class="u-dot u-dot-danger"></span></template>
      </el-table-column>
      <el-table-column label="内容" min-width="420">
        <template #default="{ row }">
          <div  class="u-font-semibold" :style="row.read ? '' : 'color:var(--mfp-color-text-primary)'">{{ row.title }}</div>
          <div  class="u-text-13px u-text-secondary u-mt-2px">{{ row.content }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="时间" width="160" :formatter="dateTimeFormatter" />
      <el-table-column label="操作" width="90" fixed="right">
        <template #default="{ row }">
          <el-button text type="primary" size="small" @click="read(row)">{{ row.read ? '已读' : '标为已读' }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination background layout="total, prev, pager, next"  class="u-justify-end u-mt-3"
                   :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { msgList, msgRead, msgReadAll, msgUnread } from '../../api'
import { useAuthStore } from '../../stores/auth'
import { dateTimeFormatter } from '../../utils/format'

const authStore = useAuthStore()
const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const filter = ref('all')
const query = reactive({ pageNum: 1, pageSize: 20, unreadOnly: false })

const load = async () => {
  loading.value = true
  try {
    query.unreadOnly = filter.value === 'unread'
    const d: any = await msgList(query)
    rows.value = d.list
    total.value = d.total
    authStore.unread = await msgUnread() as any
  } finally { loading.value = false }
}
const read = async (row: any) => {
  if (row.read) return
  await msgRead(row.receiverId)
  row.read = true
  authStore.unread = await msgUnread() as any
}
const readAll = async () => {
  await msgReadAll()
  ElMessage.success('已全部标记为已读')
  load()
}

onMounted(load)
</script>
