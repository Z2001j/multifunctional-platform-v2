<template>
  <div style="max-width:760px">
    <div class="page-card" v-if="authStore.me">
      <div style="display:flex;align-items:center;gap:16px;margin-bottom:16px">
        <el-avatar :size="56" style="background:#2563EB;font-size:22px">{{ authStore.me.name?.[0] }}</el-avatar>
        <div>
          <div style="font-size:17px;font-weight:700">{{ authStore.me.name }}</div>
          <div class="mono muted">{{ authStore.me.longNo }}</div>
        </div>
        <el-tag type="success" size="small" style="margin-left:auto">{{ authStore.me.roles?.join(', ') }}</el-tag>
      </div>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="短工号（账号）"><span class="mono">{{ authStore.me.shortNo }}</span></el-descriptions-item>
        <el-descriptions-item label="平台人员ID"><span class="mono">{{ authStore.me.empId }}</span></el-descriptions-item>
        <el-descriptions-item label="部门">{{ authStore.me.deptName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="岗位">{{ authStore.me.positionName || '—' }}</el-descriptions-item>
      </el-descriptions>
      <el-alert type="info" :closable="false" style="margin-top:12px"
                title="工号相关字段由管理员维护，本人不可修改；手机号/邮箱本人可改（唯一校验）。" />
    </div>

    <div class="page-card" style="margin-top:14px">
      <div style="font-weight:600;margin-bottom:12px" v-if="authStore.needChangePwd">
        <el-alert type="warning" :closable="false" title="首次登录：请先修改初始密码后使用平台" />
      </div>
      <div style="font-weight:600;margin-bottom:12px">修改密码</div>
      <el-form label-width="110px" style="max-width:420px">
        <el-form-item label="当前密码" required>
          <el-input v-model="pwdForm.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码" required>
          <el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="≥8位，须含字母与数字" />
          <el-progress :percentage="strength" :stroke-width="6" :color="strengthColor" style="margin-top:4px" />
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
const strengthColor = computed(() => strength.value < 40 ? '#DC2626' : strength.value < 80 ? '#D97706' : '#16A34A')

const doChange = async () => {
  if (pwdForm.newPassword !== confirmPwd.value) return ElMessage.warning('两次输入的新密码不一致')
  await changePwd(pwdForm)
  ElMessage.success('密码修改成功')
  authStore.needChangePwd = false
  localStorage.setItem('mfp_need_change', '0')
  router.push('/dashboard')
}
</script>
