<template>
  <div class="error-state" :class="`is-${size}`">
    <AppIcon :name="iconFor" :size="size === 'sm' ? 28 : 44" class="error-icon" />
    <div class="error-title">{{ error.message || '操作失败' }}</div>
    <div v-if="hint" class="muted u-text-sm u-mt-1">{{ hint }}</div>
    <div class="u-flex u-gap-2 u-mt-3">
      <el-button size="small" type="primary" @click="$emit('retry')">重试</el-button>
      <el-button v-if="showBack" size="small" @click="$emit('back')">返回</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from './AppIcon.vue'
import { SEMANTIC_ICONS } from './AppIcon'
import type { AppError, AppErrorKind } from '../utils/error'

const props = withDefaults(defineProps<{
  error: AppError
  size?: 'sm' | 'md'
  showBack?: boolean
}>(), { size: 'md', showBack: false })

defineEmits<{ retry: []; back: [] }>()

const ICONS: Record<AppErrorKind, string> = {
  network: SEMANTIC_ICONS.networkError,
  server: SEMANTIC_ICONS.serverError,
  business: SEMANTIC_ICONS.businessError,
  auth: SEMANTIC_ICONS.authError,
  unknown: SEMANTIC_ICONS.businessError,
}
const HINTS: Record<AppErrorKind, string> = {
  network: '请检查网络连接后重试',
  server: '服务正在维护，请稍后再来',
  business: '',
  auth: '重新登录后可继续操作',
  unknown: '',
}
const iconFor = computed(() => ICONS[props.error?.kind] || ICONS.unknown)
const hint = computed(() => HINTS[props.error?.kind] || '')
</script>

<style scoped>
.error-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: var(--mfp-space-10) var(--mfp-space-4);
  text-align: center;
}
.error-state.is-sm { padding: var(--mfp-space-6) var(--mfp-space-3); }
.error-icon { color: var(--mfp-color-danger); margin-bottom: var(--mfp-space-3); }
.error-state.is-sm .error-icon { margin-bottom: var(--mfp-space-2); }
.error-title { color: var(--mfp-color-text-primary); font-size: var(--mfp-font-size-base); }
.error-state.is-sm .error-title { font-size: var(--mfp-font-size-sm); }
</style>
