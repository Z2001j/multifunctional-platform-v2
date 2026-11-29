<template>
  <div class="app-shell">
    <aside class="sidebar">
      <div class="logo"><span class="logo-mark">▣</span> 功能平台</div>
      <el-menu :default-active="$route.path" background-color="#1E293B" text-color="#CBD5E1"
               active-text-color="#ffffff" router class="side-menu" unique-opened>
        <el-menu-item index="/dashboard">🏠 工作台</el-menu-item>
        <el-sub-menu index="todo-g">
          <template #title>✅ 待办中心</template>
          <el-menu-item index="/todo">待办 / 已办 / 我发起的</el-menu-item>
          <el-menu-item index="/msg">消息中心</el-menu-item>
        </el-sub-menu>
        <template v-for="m in menus" :key="m.id">
          <el-sub-menu v-if="m.children && m.children.length" :index="m.path || m.code">
            <template #title>{{ menuIcon(m.name) }} {{ m.name }}</template>
            <el-menu-item v-for="c in m.children" :key="c.id" :index="c.path || c.code">
              {{ c.name }}
            </el-menu-item>
          </el-sub-menu>
          <el-menu-item v-else :index="m.path || m.code">{{ menuIcon(m.name) }} {{ m.name }}</el-menu-item>
        </template>
        <el-menu-item index="/me">👤 个人中心</el-menu-item>
      </el-menu>
    </aside>

    <div class="main">
      <header class="topbar">
        <span class="crumb">{{ $route.meta.title || '' }}</span>
        <div style="flex:1"></div>
        <el-badge :value="authStore.unread || undefined" :hidden="!authStore.unread" style="margin-right:16px;">
          <el-button text @click="$router.push('/msg')">🔔</el-button>
        </el-badge>
        <el-dropdown>
          <div class="user-chip">
            <el-avatar :size="30" style="background:#2563EB">{{ (authStore.me?.name || '用户')[0] }}</el-avatar>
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
      <div class="page-body">
        <router-view />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { msgUnread, logout } from '../api'

const authStore = useAuthStore()
const router = useRouter()

const menus = computed(() => (authStore.me?.menus || []).filter((m: any) => m.code !== 'menu:dashboard' && m.code !== 'menu:me'))

const ICONS: Record<string, string> = {
  '待办中心': '✅', '人员管理': '👤', '部门管理': '🏢', '流程管理': '📋', '系统管理': '⚙️'
}
const menuIcon = (name: string) => ICONS[name] || '📄'

let timer: any = null
onMounted(async () => {
  await authStore.loadMe()
  const refresh = async () => {
    try { authStore.unread = await msgUnread() as any } catch { /* ignore */ }
  }
  await refresh()
  timer = setInterval(refresh, 30000)
})
onUnmounted(() => clearInterval(timer))

const doLogout = async () => {
  try { await logout() } catch { /* ignore */ }
  authStore.clear()
  router.push('/login')
}
</script>

<style scoped>
.app-shell { display: flex; min-height: 100vh; }
.sidebar { width: 220px; background: #1E293B; flex-shrink: 0; position: sticky; top: 0; height: 100vh; overflow-y: auto; }
.logo { height: 56px; display: flex; align-items: center; gap: 10px; padding: 0 16px; color: #fff; font-size: 16px; font-weight: 600; border-bottom: 1px solid #2b3a52; }
.logo-mark { width: 28px; height: 28px; border-radius: 6px; background: #2563EB; display: flex; align-items: center; justify-content: center; font-size: 14px; }
.side-menu { border-right: none; }
.side-menu :deep(.el-menu-item.is-active) { background: #2563EB !important; }
.side-menu :deep(.el-menu-item:hover), .side-menu :deep(.el-sub-menu__title:hover) { background: #334155 !important; }
.main { flex: 1; min-width: 0; display: flex; flex-direction: column; }
.topbar { height: 56px; background: #fff; border-bottom: 1px solid #E5E7EB; display: flex; align-items: center; padding: 0 20px; position: sticky; top: 0; z-index: 50; }
.crumb { color: #6B7280; font-size: 13px; font-weight: 600; }
.user-chip { display: flex; align-items: center; gap: 8px; cursor: pointer; }
.u-name { font-size: 13px; line-height: 1.2; }
.u-no { color: #9CA3AF; font-size: 11px; line-height: 1.2; }
.page-body { padding: 16px 20px; flex: 1; }
</style>
