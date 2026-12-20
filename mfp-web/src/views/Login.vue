<template>
  <div class="login-wrap">
    <div class="login-card">
      <div class="brand">
        <div class="brand-title">功能平台</div>
        <div class="brand-sub">统一账号 · 组织 · 流程 · 工作台<br>一人一档，一号通行</div>
        <div class="brand-foot">内部服务平台 · 仅限授权员工使用</div>
      </div>
      <div class="form-side">
        <div class="form-title">账号登录</div>
        <div class="form-tip">请使用短工号登录，首次登录需修改初始密码</div>
        <el-form @keyup.enter="doLogin">
          <el-form-item>
            <el-input v-model="form.loginName" placeholder="短工号，如 z00000001" size="large" />
          </el-form-item>
          <el-form-item>
            <el-input v-model="form.password" type="password" show-password placeholder="初始密码为短工号加感叹号" size="large" />
          </el-form-item>
          <el-button type="primary" size="large"  class="u-w-full" :loading="loading" @click="doLogin">登 录</el-button>
        </el-form>
        <div class="agree-tip">登录即代表同意《内部平台使用规范》</div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { login } from '../api'
import { useAuthStore } from '../stores/auth'

const form = reactive({ loginName: '', password: '' })
const loading = ref(false)
const router = useRouter()
const authStore = useAuthStore()

const doLogin = async () => {
  if (!form.loginName || !form.password) return ElMessage.warning('请输入账号与密码')
  loading.value = true
  try {
    const data: any = await login(form)
    authStore.setToken(data.token, data.needChangePwd)
    await authStore.loadMe()
    router.push(data.needChangePwd ? '/me' : '/dashboard')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-wrap { min-height: 100vh; background: linear-gradient(135deg, var(--mfp-color-primary-bg) 0%, var(--mfp-color-bg-page) 60%); display: flex; align-items: center; justify-content: center; }
.login-card { display: flex; width: 860px; background: var(--mfp-color-bg-card); border-radius: 12px; box-shadow: 0 10px 30px rgba(0,0,0,.15); overflow: hidden; }
.brand { flex: 1.1; background: linear-gradient(160deg, var(--mfp-color-primary), var(--mfp-color-primary-700)); color: var(--mfp-color-bg-card); padding: 48px 40px; display: flex; flex-direction: column; justify-content: center; }
.brand-title { font-size: 26px; font-weight: 700; margin-bottom: 10px; }
.brand-sub { font-size: 14px; opacity: .85; line-height: 1.9; }
.brand-foot { margin-top: 40px; font-size: 12px; opacity: .6; }
.form-side { flex: 1; padding: 48px 40px; }
.form-title { font-size: 20px; font-weight: 600; margin-bottom: 6px; }
.form-tip { color: var(--mfp-color-text-tertiary); font-size: 12px; margin-bottom: 24px; }
.agree-tip { text-align: center; color: var(--mfp-color-text-tertiary); font-size: 12px; margin-top: 16px; }
@media (max-width: 900px) { .login-card { flex-direction: column; width: 92%; } .brand { padding: 32px; } }
</style>
