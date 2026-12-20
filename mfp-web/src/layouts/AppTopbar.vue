<template>
  <header class="topbar">
    <!-- 平台标识：仅独立详情页显示（主框架侧栏已有，避免重复） -->
    <div v-if="showBrand" class="brand" @click="$router.push('/dashboard')">
      <span class="brand-mark"><AppIcon name="Grid" :size="16" /></span>
      <span class="brand-name">功能平台</span>
    </div>
    <!-- 面包屑：与顶栏同一栏（主流做法），不再单独占一行 -->
    <AppBreadcrumb v-if="withBreadcrumb" :tail="crumbTail" />
    <div class="u-flex-1"></div>
    <el-button
      text
      class="theme-btn"
      :title="themeStore.isDark ? '切换到浅色主题' : '切换到深色主题'"
      :aria-label="themeStore.isDark ? '切换到浅色主题' : '切换到深色主题'"
      @click="themeStore.toggle()"
    >
      <AppIcon :name="themeStore.isDark ? 'Sunny' : 'Moon'" :size="18" />
    </el-button>
    <el-badge :value="authStore.unread || undefined" :hidden="!authStore.unread" class="msg-badge">
      <el-button text class="msg-btn" @click="$router.push('/msg')" aria-label="消息中心">
        <AppIcon name="Bell" :size="18" />
      </el-button>
    </el-badge>
    <el-dropdown>
      <div class="user-chip">
        <el-avatar :size="30" class="avatar-brand">{{ (authStore.me?.name || '用户')[0] }}</el-avatar>
        <span>
          <div class="u-name">{{ authStore.me?.name }}</div>
          <div class="u-no mono">{{ authStore.me?.longNo }}</div>
        </span>
      </div>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item @click="$router.push('/me')">个人中心</el-dropdown-item>
          <el-dropdown-item divided @click="doLogout">退出登录</el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>
  </header>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { useThemeStore } from '../stores/theme'
import { msgUnread, logout } from '../api'
import AppIcon from '../components/AppIcon.vue'
import AppBreadcrumb from './AppBreadcrumb.vue'

/** showBrand：独立详情页无侧栏时显示平台标识；withBreadcrumb：顶栏内嵌面包屑；crumbTail：面包屑末级覆盖（如流程单号） */
defineProps<{ showBrand?: boolean; withBreadcrumb?: boolean; crumbTail?: string }>()

const authStore = useAuthStore()
const themeStore = useThemeStore()
const router = useRouter()

let timer: any = null
onMounted(async () => {
  if (!authStore.me) {
    try { await authStore.loadMe() } catch { /* 会话失效时守卫会处理，此处静默 */ }
  }
  const refresh = async () => {
    try { authStore.unread = await msgUnread() as any } catch { /* 轮询失败静默：下次重试即可，不打扰用户 */ }
  }
  await refresh()
  timer = setInterval(refresh, 30000)
})
onUnmounted(() => clearInterval(timer))

const doLogout = async () => {
  try { await logout() } catch { /* 退出失败不影响本地会话清理 */ }
  authStore.clear()
  router.push('/login')
}
</script>

<style scoped>
.topbar {
  height: var(--mfp-layout-topbar-height);
  background: var(--mfp-color-bg-card);
  border-bottom: 1px solid var(--mfp-color-border);
  display: flex;
  align-items: center;
  padding: 0 var(--mfp-space-5);
  position: sticky;
  top: 0;
  z-index: var(--mfp-z-topbar);
}
.brand { display: flex; align-items: center; gap: var(--mfp-space-2); cursor: pointer; }
.brand-mark {
  width: 28px;
  height: 28px;
  border-radius: var(--mfp-radius-md);
  background: var(--mfp-color-primary);
  color: var(--mfp-color-text-on-primary);
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.brand-name { font-size: var(--mfp-font-size-md); font-weight: var(--mfp-font-weight-semibold); color: var(--mfp-color-text-primary); }
.theme-btn { padding: 0 var(--mfp-space-1); margin-right: var(--mfp-space-2); }
.msg-badge { margin-right: var(--mfp-space-4); }
.msg-btn { padding: 0 var(--mfp-space-1); }
.msg-badge :deep(.el-badge__content) {
  right: 2px;
  transform: translateY(-50%) translateX(40%);
}
.user-chip { display: flex; align-items: center; gap: var(--mfp-space-2); cursor: pointer; }
.avatar-brand { background: var(--mfp-color-primary); }
.u-name { font-size: var(--mfp-font-size-sm); line-height: var(--mfp-line-height-tight); }
.u-no { color: var(--mfp-color-text-tertiary); font-size: var(--mfp-font-size-xs); line-height: var(--mfp-line-height-tight); }
</style>
