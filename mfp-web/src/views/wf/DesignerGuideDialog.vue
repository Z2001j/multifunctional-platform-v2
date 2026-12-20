<template>
  <el-dialog
    :model-value="modelValue"
    title="流程设计器操作指引"
    width="620px"
    top="10vh"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="guide-body">
      <div class="guide-block">
        <div class="guide-title"><span class="guide-index">1</span>添加节点</div>
        <div class="guide-text">从左侧节点库把节点拖入画布，或直接点击节点快速添加。开始 / 结束节点不可删除。</div>
      </div>
      <div class="guide-block">
        <div class="guide-title"><span class="guide-index">2</span>连接线与条件</div>
        <div class="guide-text">从节点右侧圆点拖到目标节点左侧圆点建立连线；点击连线可编辑 Aviator 条件或删除。</div>
      </div>
      <div class="guide-block">
        <div class="guide-title"><span class="guide-index">3</span>属性面板</div>
        <div class="guide-text">选中节点后，右侧面板提供 7 个页签：基本、处理人、表单/按钮、消息待办、节点层级、子流程、字段权限。</div>
      </div>
      <div class="guide-block">
        <div class="guide-title"><span class="guide-index">4</span>快捷键与顶栏功能</div>
        <div class="guide-text">
          Shift 框选 · Ctrl+C/V 复制粘贴 · Ctrl+Z/Y 撤销重做 · Del 删除 · Ctrl+A 全选 · 右键菜单 · 自动布局。<br>
          顶栏还可使用：版本对比、模拟运行、导出 SVG、校验、保存草稿与发布。
        </div>
      </div>
      <el-checkbox v-model="dontShow" class="guide-check">不再显示（下次进入不再自动弹出）</el-checkbox>
    </div>
    <template #footer>
      <el-button type="primary" @click="confirm">知道了</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'

const props = defineProps<{ modelValue: boolean }>()
const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'confirm', dontShow: boolean): void
}>()

const dontShow = ref(false)

watch(() => props.modelValue, (visible: boolean) => {
  if (visible) dontShow.value = false
})

const confirm = () => {
  emit('confirm', dontShow.value)
  emit('update:modelValue', false)
}
</script>

<style scoped>
.guide-body { font-size: 13px; color: var(--mfp-color-text-secondary); }
.guide-block { padding: 10px 12px; margin-bottom: 8px; background: var(--mfp-color-bg-muted); border: 1px solid var(--mfp-color-border); border-radius: var(--mfp-radius-md); }
.guide-title { display: flex; align-items: center; gap: 8px; font-size: 13px; font-weight: var(--mfp-font-weight-semibold); color: var(--mfp-color-text-primary); margin-bottom: 4px; }
.guide-index { display: inline-flex; align-items: center; justify-content: center; width: 20px; height: 20px; border-radius: var(--mfp-radius-full); background: var(--mfp-color-primary); color: var(--mfp-color-text-on-primary); font-size: 11px; }
.guide-text { line-height: var(--mfp-line-height-relaxed); }
.guide-check { margin-top: 6px; }
</style>
