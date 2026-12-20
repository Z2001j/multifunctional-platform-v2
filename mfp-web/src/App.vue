<template>
  <router-view />
</template>

<script setup lang="ts">
</script>

<!--
  全局样式已迁移至 src/styles/（tokens / reset / utilities / element-overrides），
  统一由 main.ts 在 element-plus/dist/index.css 之后引入。
  禁止在此处恢复 <style> 全局块，避免与工具类层冲突。
-->
