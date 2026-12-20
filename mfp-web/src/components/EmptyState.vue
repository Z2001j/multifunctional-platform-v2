<template>
  <div class="empty-state" :class="`is-${size}`">
    <AppIcon :name="icon" :size="size === 'sm' ? 28 : 48" class="empty-icon" />
    <div class="empty-text">{{ text }}</div>
    <div v-if="hint" class="muted u-text-sm empty-hint">{{ hint }}</div>
    <el-button v-if="actionText" type="primary" size="small" class="u-mt-3" @click="$emit('action')">
      {{ actionText }}
    </el-button>
  </div>
</template>

<script setup lang="ts">
import AppIcon from './AppIcon.vue'
import { SEMANTIC_ICONS } from './AppIcon'

withDefaults(defineProps<{
  icon?: string
  text?: string
  hint?: string
  actionText?: string
  size?: 'sm' | 'md'
}>(), {
  icon: SEMANTIC_ICONS.empty,
  text: '暂无数据',
  size: 'md',
})

defineEmits<{ action: [] }>()
</script>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: var(--mfp-space-10) var(--mfp-space-4);
  color: var(--mfp-color-text-tertiary);
  text-align: center;
}
.empty-state.is-sm { padding: var(--mfp-space-6) var(--mfp-space-3); }
.empty-icon { color: var(--mfp-color-border-strong); margin-bottom: var(--mfp-space-3); }
.empty-state.is-sm .empty-icon { margin-bottom: var(--mfp-space-2); }
.empty-text { color: var(--mfp-color-text-secondary); font-size: var(--mfp-font-size-base); }
.empty-state.is-sm .empty-text { font-size: var(--mfp-font-size-sm); }
.empty-hint { margin-top: var(--mfp-space-1); }
</style>
