<template>
  <router-view />
</template>

<script setup lang="ts">
</script>

<style>
* { margin: 0; padding: 0; box-sizing: border-box; }
html, body, #app { height: 100%; font-family: -apple-system, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif; }
body { background: #F5F7FA; color: #1F2937; font-size: 14px; }
.mono { font-family: Consolas, Menlo, monospace; font-size: 12.5px; }
.page-card { background: #fff; border-radius: 6px; padding: 16px; }
.toolbar { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.muted { color: #9CA3AF; font-size: 12px; }
</style>
