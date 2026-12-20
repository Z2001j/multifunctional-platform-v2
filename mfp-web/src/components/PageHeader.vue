<template>
  <div class="page-header">
    <div class="u-flex u-items-center u-gap-2">
      <h2 v-if="title" class="page-title">{{ title }}</h2>
      <span v-if="subtitle" class="muted u-text-sm">{{ subtitle }}</span>
    </div>
    <div class="page-actions"><slot /></div>
  </div>
</template>

<script setup lang="ts">
defineProps<{ title?: string; subtitle?: string }>()
</script>

<style scoped>
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--mfp-space-3);
  margin-bottom: var(--mfp-space-3);
  flex-wrap: wrap;
}
.page-title {
  font-size: var(--mfp-font-size-lg);
  font-weight: var(--mfp-font-weight-semibold);
  color: var(--mfp-color-text-primary);
}
.page-actions {
  display: flex;
  align-items: center;
  gap: var(--mfp-space-2);
  flex-wrap: wrap;
}
</style>
