<template>
  <div class="app-shell">
    <aside class="sidebar">
      <div class="logo">
        <span class="logo-mark"><AppIcon name="Grid" :size="16" /></span>
        功能平台
      </div>
      <el-menu
        :default-active="$route.path"
        :background-color="'var(--mfp-color-sidebar-bg)'"
        :text-color="'var(--mfp-color-sidebar-text)'"
        :active-text-color="'var(--mfp-color-sidebar-text-active)'"
        router
        class="side-menu"
        unique-opened
      >
        <el-menu-item index="/dashboard">
          <AppIcon name="HomeFilled" /> <span>工作台</span>
        </el-menu-item>
        <template v-for="m in menus" :key="m.id">
          <el-sub-menu v-if="m.children && m.children.length" :index="m.path || m.code">
            <template #title>
              <AppIcon :name="menuIcon(m.name)" /> <span>{{ m.name }}</span>
            </template>
            <el-menu-item v-for="c in m.children" :key="c.id" :index="c.path || c.code">
              {{ c.name }}
            </el-menu-item>
          </el-sub-menu>
          <el-menu-item v-else :index="m.path || m.code">
            <AppIcon :name="menuIcon(m.name)" /> <span>{{ m.name }}</span>
          </el-menu-item>
        </template>
        <!-- 后端菜单未下发「消息中心」，此处显式保留入口；待办中心由 menu:todo 渲染，避免重复 -->
        <el-menu-item index="/msg"><AppIcon name="Bell" /> <span>消息中心</span></el-menu-item>
        <el-menu-item index="/me"><AppIcon name="User" /> <span>个人中心</span></el-menu-item>
      </el-menu>
    </aside>

    <div class="main">
      <AppTopbar with-breadcrumb />
      <div class="page-body">
        <router-view />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useAuthStore } from '../stores/auth'
import AppIcon from '../components/AppIcon.vue'
import AppTopbar from './AppTopbar.vue'
import { MENU_NAME_ICONS, MENU_FALLBACK_ICON } from '../components/AppIcon'

const authStore = useAuthStore()

const menus = computed(() =>
  (authStore.me?.menus || []).filter((m: any) => m.code !== 'menu:dashboard' && m.code !== 'menu:me'),
)

/** 菜单中文名 → 图标（后端 code 不稳定时按名称兜底） */
const menuIcon = (name: string) => MENU_NAME_ICONS[name] || MENU_FALLBACK_ICON

// 侧栏菜单依赖用户信息；顶栏的加载/轮询/退出逻辑已由 AppTopbar 统一处理
onMounted(async () => {
  if (!authStore.me) {
    try { await authStore.loadMe() } catch { /* 会话失效时守卫会处理 */ }
  }
})
</script>

<style scoped>
.app-shell { display: flex; min-height: 100vh; }
.sidebar {
  width: var(--mfp-layout-sidebar-width);
  background: var(--mfp-color-sidebar-bg);
  flex-shrink: 0;
  position: sticky;
  top: 0;
  height: 100vh;
  overflow-y: auto;
  z-index: var(--mfp-z-sidebar);
}
.logo {
  height: var(--mfp-layout-logo-height);
  display: flex;
  align-items: center;
  gap: var(--mfp-space-2);
  padding: 0 var(--mfp-space-4);
  color: var(--mfp-color-text-primary);
  font-size: var(--mfp-font-size-md);
  font-weight: var(--mfp-font-weight-semibold);
  border-bottom: 1px solid var(--mfp-color-sidebar-divider);
}
.logo-mark {
  width: 28px;
  height: 28px;
  border-radius: var(--mfp-radius-md);
  background: var(--mfp-color-primary);
  color: var(--mfp-color-text-on-primary);
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.side-menu { border-right: none; }
.side-menu :deep(.el-menu-item.is-active) { background: var(--mfp-color-sidebar-active-bg) !important; }
.side-menu :deep(.el-menu-item:hover),
.side-menu :deep(.el-sub-menu__title:hover) { background: var(--mfp-color-sidebar-hover-bg) !important; }
.main { flex: 1; min-width: 0; display: flex; flex-direction: column; }
.page-body { padding: var(--mfp-space-4) var(--mfp-space-5); flex: 1; }
</style>
