<template>
  <div class="app-table">
    <el-table
      v-loading="loading"
      :data="data"
      :row-key="rowKey"
      :empty-text="emptyText"
      size="default"
      v-bind="$attrs"
    >
      <slot />
      <template #empty>
        <slot name="empty">
          <EmptyState size="sm" :text="emptyText" />
        </slot>
      </template>
    </el-table>
    <div v-if="showPagination" class="pagination-wrap">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next, jumper"
        :total="total"
        :current-page="page"
        :page-size="pageSize"
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import EmptyState from './EmptyState.vue'

const props = withDefaults(defineProps<{
  data: any[]
  loading?: boolean
  total?: number
  page?: number
  pageSize?: number
  emptyText?: string
  rowKey?: string
  showPagination?: boolean
}>(), {
  loading: false,
  total: 0,
  page: 1,
  pageSize: 10,
  emptyText: '暂无数据',
  rowKey: 'id',
  showPagination: false,
})

const emit = defineEmits<{
  'update:page': [number]
  'update:pageSize': [number]
  'page-change': [number]
  'size-change': [number]
}>()

const onPageChange = (p: number) => {
  emit('update:page', p)
  emit('page-change', p)
}
const onSizeChange = (s: number) => {
  emit('update:pageSize', s)
  emit('size-change', s)
}

// 避免 props 在模板中未使用导致 lint 提示（保留引用便于后续扩展）
void props
</script>

<style scoped>
.app-table { width: 100%; }
.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--mfp-space-3);
}
</style>
