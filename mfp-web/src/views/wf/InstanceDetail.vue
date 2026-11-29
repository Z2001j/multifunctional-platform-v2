<template>
  <div class="page-card" v-if="data">
    <div class="toolbar">
      <div>
        <b style="font-size:15px">{{ data.instance?.title }}</b>
        <el-tag size="small" :type="data.instance?.status === 'RUNNING' ? 'primary' : 'success'" style="margin-left:8px">
          {{ { RUNNING: '运行中', COMPLETED: '已办结', TERMINATED: '已撤单' }[data.instance?.status] }}</el-tag>
      </div>
      <div>
        <el-button size="small" v-if="data.instance?.status === 'RUNNING'" @click="doUrge">催办</el-button>
        <el-button size="small" v-if="data.instance?.status === 'RUNNING'" @click="doRecall">撤回</el-button>
        <el-button size="small" type="danger" plain v-if="data.instance?.status === 'RUNNING'" @click="doTerminate">撤单</el-button>
        <el-button size="small" @click="$router.back()">返回</el-button>
      </div>
    </div>

    <el-descriptions :column="3" border size="small">
      <el-descriptions-item label="流程">{{ data.definition?.name }} v{{ data.definition?.version }}</el-descriptions-item>
      <el-descriptions-item label="发起人"><span class="mono">{{ data.instance?.initiatorId }}</span></el-descriptions-item>
      <el-descriptions-item label="当前节点">{{ data.instance?.currentNode || '—' }}</el-descriptions-item>
    </el-descriptions>

    <div class="section-title">表单数据（服务端按字段权限裁剪后返回）</div>
    <el-descriptions :column="2" border size="small" v-if="Object.keys(data.formData || {}).length">
      <el-descriptions-item v-for="(v, k) in data.formData" :key="k" :label="String(k)">
        {{ Array.isArray(v) ? v.join('、') : v }}
      </el-descriptions-item>
    </el-descriptions>
    <el-empty v-else description="暂无数据或无权查看任何字段" :image-size="60" />

    <el-alert type="info" :closable="false" style="margin-top:10px"
              title="字段级权限由服务端裁剪接口响应实现：无权字段不出现在上方数据中（前端零信任）。" />

    <div class="section-title">审批轨迹</div>
    <el-timeline style="padding-left:6px">
      <el-timeline-item v-for="t in data.trace" :key="t.id"
                        :type="t.action === 'AGREE' ? 'success' : t.action === 'REJECT' ? 'danger' : 'primary'">
        <div style="font-weight:600">{{ t.nodeName || t.nodeKey }} · {{ actionText(t.action) }}</div>
        <div class="muted">{{ t.operatorId }} · {{ t.createdAt }}
          <span v-if="t.targetId"> → {{ t.targetId }}</span></div>
        <div v-if="t.opinion" style="font-size:13px;margin-top:3px">{{ t.opinion }}</div>
      </el-timeline-item>
    </el-timeline>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { instanceDetail, instanceUrge, instanceRecall, instanceTerminate } from '../../api'

const route = useRoute()
const data = ref<any>(null)

const actionText = (a: string) => ({
  CREATE: '发起', AGREE: '同意', REJECT: '驳回', TRANSFER: '转审', RECALL: '撤回',
  TERMINATE: '撤单', URGE: '催办', SAVE: '保存', CC: '抄送', SUBMIT: '提交', SERVICE: '自动'
} as any)[a] || a

const load = async () => {
  data.value = await instanceDetail(route.params.instanceId as string)
}
const doUrge = async () => {
  const n: any = await instanceUrge(route.params.instanceId as string)
  ElMessage.success(`已催办 ${n} 人`)
  load()
}
const doRecall = async () => {
  await ElMessageBox.confirm('撤回后流程退回上一节点重新处理。确认撤回？', '撤回', { type: 'warning' })
  try {
    await instanceRecall(route.params.instanceId as string)
    ElMessage.success('已撤回')
    load()
  } catch { /* 已被处理时后端拒绝 */ }
}
const doTerminate = async () => {
  const { value } = await ElMessageBox.prompt('请输入撤单原因', '撤单', { inputPattern: /\S+/, inputErrorMessage: '原因必填' })
  await instanceTerminate(route.params.instanceId as string, value)
  ElMessage.success('已撤单')
  load()
}

onMounted(load)
</script>

<style scoped>
.section-title { font-size: 13px; font-weight: 600; margin: 16px 0 10px; padding-left: 8px; border-left: 3px solid #2563EB; }
</style>
