<template>
  <LoadingState v-if="!authStore.me" type="detail" />
  <div v-else class="u-mw-760px">
    <div class="page-card">
      <div  class="u-flex u-items-center u-gap-16px u-mb-16px">
        <el-avatar :size="56"  class="u-bg-brand u-text-22px">{{ authStore.me.name?.[0] }}</el-avatar>
        <div>
          <div  class="u-text-17px u-font-bold">{{ authStore.me.name }}</div>
          <div class="mono muted">{{ authStore.me.longNo }}</div>
        </div>
        <el-tag type="success" size="small"  class="u-ml-auto">{{ authStore.me.roles?.join(', ') }}</el-tag>
      </div>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="短工号（账号）"><span class="mono">{{ authStore.me.shortNo }}</span></el-descriptions-item>
        <el-descriptions-item label="平台人员ID"><span class="mono">{{ authStore.me.empId }}</span></el-descriptions-item>
        <el-descriptions-item label="部门">{{ authStore.me.deptName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="岗位">{{ authStore.me.positionName || '—' }}</el-descriptions-item>
      </el-descriptions>
      <el-alert type="info" :closable="false"  class="u-mt-3"
                title="工号相关字段由管理员维护，本人不可修改；手机号/邮箱本人可改（唯一校验）。" />
    </div>

    <div class="page-card u-mt-14px">
      <div  class="u-font-semibold u-mb-12px" v-if="authStore.needChangePwd">
        <el-alert type="warning" :closable="false" title="首次登录：请先修改初始密码后使用平台" />
      </div>
      <div  class="u-font-semibold u-mb-12px">修改密码</div>
      <el-form label-width="110px"  class="u-mw-420px">
        <el-form-item label="当前密码" required>
          <el-input v-model="pwdForm.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码" required>
          <el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="≥8位，须含字母与数字" />
          <el-progress :percentage="strength" :stroke-width="6" :color="strengthColor"  class="u-mt-1" />
        </el-form-item>
        <el-form-item label="确认新密码" required>
          <el-input v-model="confirmPwd" type="password" show-password />
        </el-form-item>
        <el-button type="primary" @click="doChange">确认修改</el-button>
      </el-form>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useRouter } from 'vue-router'
import { changePwd } from '../../api'
import { useAuthStore } from '../../stores/auth'
import LoadingState from '../../components/LoadingState.vue'

const authStore = useAuthStore()
const router = useRouter()
const pwdForm = reactive({ oldPassword: '', newPassword: '' })
const confirmPwd = ref('')

const strength = computed(() => {
  const p = pwdForm.newPassword
  let s = 0
  if (p.length >= 8) s += 40
  if (/[a-zA-Z]/.test(p) && /\d/.test(p)) s += 40
  if (p.length >= 12) s += 20
  return Math.min(s, 100)
})
const strengthColor = computed(() => strength.value < 40 ? 'var(--mfp-color-danger)' : strength.value < 80 ? 'var(--mfp-color-warning)' : 'var(--mfp-color-success)')

const doChange = async () => {
  if (pwdForm.newPassword !== confirmPwd.value) return ElMessage.warning('两次输入的新密码不一致')
  await changePwd(pwdForm)
  ElMessage.success('密码修改成功')
  authStore.needChangePwd = false
  localStorage.setItem('mfp_need_change', '0')
  router.push('/dashboard')
}
</script>
