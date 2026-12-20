<template>
  <div class="page-state">
    <!-- 优先级 1：错误 -->
    <slot v-if="error" name="error" :error="error">
      <ErrorState :error="error" @retry="$emit('retry')" />
    </slot>

    <!-- 优先级 2：首屏加载（无数据时用骨架，有数据时外部可用 v-loading 保留旧数据） -->
    <slot v-else-if="loading && !hasData" name="skeleton">
      <LoadingState :type="skeletonType" :rows="skeletonRows" />
    </slot>

    <!-- 优先级 3：空态 -->
    <slot v-else-if="empty" name="empty">
      <EmptyState />
    </slot>

    <!-- 优先级 4：正常内容 -->
    <slot v-else />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import ErrorState from './ErrorState.vue'
import LoadingState from './LoadingState.vue'
import EmptyState from './EmptyState.vue'
import type { AppError } from '../utils/error'

const props = withDefaults(defineProps<{
  loading?: boolean
  error?: AppError | null
  empty?: boolean
  skeletonType?: 'list' | 'detail' | 'grid' | 'designer'
  skeletonRows?: number
  hasData?: boolean
}>(), {
  skeletonType: 'list',
  skeletonRows: 5,
  hasData: false,
})

defineEmits<{ retry: [] }>()

// 供模板判断使用（显式计算避免 v-else-if 中重复 props 访问）
const hasData = computed(() => props.hasData)
</script>

<style scoped>
.page-state { min-height: 80px; }
</style>
