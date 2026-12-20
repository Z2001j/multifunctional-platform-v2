<template>
  <nav class="crumbbar">
    <el-breadcrumb separator="/">
      <el-breadcrumb-item v-for="(c, i) in crumbs" :key="i">
        <router-link v-if="c.path && i < crumbs.length - 1" :to="c.path">{{ c.name }}</router-link>
        <span v-else class="crumb-current">{{ c.name }}</span>
      </el-breadcrumb-item>
    </el-breadcrumb>
  </nav>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '../stores/auth'

/** tail：末级路径覆盖（如流程单号）；不传则从菜单树自动推导当前路径 */
const props = defineProps<{ tail?: string }>()

const authStore = useAuthStore()
const route = useRoute()

interface Crumb { name: string; path?: string }

/** 在菜单树中查找路径对应的节点链（含自身） */
const findChain = (menus: any[], target: string, trail: any[] = []): any[] | null => {
  for (const m of menus || []) {
    const chain = [...trail, m]
    if (m.path === target) return chain
    if (m.children?.length) {
      const hit = findChain(m.children, target, chain)
      if (hit) return hit
    }
  }
  return null
}

const crumbs = computed<Crumb[]>(() => {
  const path = route.path
  // 详情页：用流程管理→流程实例→单号
  if (props.tail && path.startsWith('/instance/')) {
    return [
      { name: '首页', path: '/dashboard' },
      { name: '流程管理', path: '/wf' },
      { name: '流程实例', path: '/wf/instance' },
      { name: props.tail }
    ]
  }
  if (path === '/dashboard') return [{ name: '首页' }]

  const chain = findChain(authStore.menus, path)
  const list: Crumb[] = [{ name: '首页', path: '/dashboard' }]
  if (chain?.length) {
    for (const m of chain) list.push({ name: m.name, path: m.path || undefined })
  } else {
    // 菜单树里没有的路由（如 /wf/designer/:id）：按首段路径补父级，再接路由标题
    const firstSeg = '/' + path.split('/').filter(Boolean)[0]
    const parentChain = findChain(authStore.menus, firstSeg)
    if (parentChain?.length) {
      for (const m of parentChain) list.push({ name: m.name, path: m.path || undefined })
    }
    const title = route.meta.title
    if (title && list[list.length - 1].name !== String(title)) list.push({ name: String(title) })
  }
  return list
})
</script>

<style scoped>
.crumbbar {
  display: flex;
  align-items: center;
  min-width: 0;
  padding-left: var(--mfp-space-3);
  margin-left: var(--mfp-space-3);
  border-left: 1px solid var(--mfp-color-border);
}
.crumbbar :deep(.el-breadcrumb) {
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  white-space: nowrap;
}
.crumbbar :deep(.el-breadcrumb__inner a) { color: var(--mfp-color-text-secondary); font-weight: var(--mfp-font-weight-normal); }
.crumbbar :deep(.el-breadcrumb__inner a:hover) { color: var(--mfp-color-primary); }
.crumb-current { color: var(--mfp-color-text-primary); font-weight: var(--mfp-font-weight-semibold); }
</style>
