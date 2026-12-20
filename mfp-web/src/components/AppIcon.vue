<template>
  <component
    v-if="iconComponent"
    :is="iconComponent"
    class="mfp-icon"
    :style="iconStyle"
    aria-hidden="true"
  />
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { ICON_REGISTRY } from './AppIcon'

const props = withDefaults(defineProps<{
  name: string
  size?: number | string
  color?: string
}>(), {
  size: '1em',
  color: 'currentColor',
})

const iconComponent = computed(() => {
  const c = ICON_REGISTRY[props.name]
  if (!c) {
    console.warn(`[AppIcon] 未注册的图标名: ${props.name}`)
  }
  return c
})

/** 仅动态值允许内联：size/color 来自调用方，不写死色值 */
const iconStyle = computed(() => ({
  width: typeof props.size === 'number' ? `${props.size}px` : props.size,
  height: typeof props.size === 'number' ? `${props.size}px` : props.size,
  color: props.color,
}))
</script>

<style scoped>
.mfp-icon {
  display: inline-block;
  vertical-align: -0.15em;
  flex-shrink: 0;
}
</style>
