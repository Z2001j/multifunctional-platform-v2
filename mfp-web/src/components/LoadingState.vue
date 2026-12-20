<template>
  <div class="loading-state" :class="`is-${type}`">
    <template v-if="type === 'spinner'">
      <el-icon class="spin"><Loading /></el-icon>
      <span v-if="text" class="muted u-text-sm u-ml-2">{{ text }}</span>
    </template>
    <template v-else-if="type === 'detail'">
      <el-skeleton :rows="rows" animated />
    </template>
    <template v-else-if="type === 'grid'">
      <div class="grid-skeleton">
        <el-skeleton v-for="i in columns" :key="i" :rows="2" animated />
      </div>
    </template>
    <template v-else-if="type === 'designer'">
      <div class="designer-skeleton">
        <el-skeleton :rows="3" animated />
        <div class="designer-canvas"><el-icon class="spin"><Loading /></el-icon></div>
      </div>
    </template>
    <template v-else>
      <el-skeleton :rows="rows" animated />
    </template>
  </div>
</template>

<script setup lang="ts">
import { Loading } from '@element-plus/icons-vue'

withDefaults(defineProps<{
  type?: 'list' | 'detail' | 'grid' | 'designer' | 'spinner'
  rows?: number
  columns?: number
  text?: string
}>(), {
  type: 'list',
  rows: 5,
  columns: 3,
  text: '加载中…',
})
</script>

<style scoped>
.loading-state { padding: var(--mfp-space-2) 0; }
.grid-skeleton { display: grid; grid-template-columns: repeat(3, 1fr); gap: var(--mfp-space-3); }
.designer-canvas {
  min-height: 240px;
  margin-top: var(--mfp-space-3);
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--mfp-color-bg-muted);
  border-radius: var(--mfp-radius-md);
  font-size: var(--mfp-font-size-2xl);
  color: var(--mfp-color-text-tertiary);
}
.spin { animation: mfp-spin 1s linear infinite; }
@keyframes mfp-spin { to { transform: rotate(360deg); } }
</style>
