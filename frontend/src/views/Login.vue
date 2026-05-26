<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { login, register, type AuthParams } from '@/api/auth'

type AuthMode = 'login' | 'register'

const router = useRouter()

const mode = ref<AuthMode>('login')
const form = ref<AuthParams>({
  username: '',
  password: ''
})

const loading = ref(false)
const errorMsg = ref('')
const successMsg = ref('')

const isLogin = computed(() => mode.value === 'login')
const titleText = computed(() => (isLogin.value ? '登录系统' : '注册账号'))
const subtitleText = computed(() =>
  isLogin.value ? '请输入用户名和密码进入系统' : '创建一个新账号后自动进入系统'
)
const submitText = computed(() => {
  if (loading.value) {
    return isLogin.value ? '登录中...' : '注册中...'
  }
  return isLogin.value ? '登 录' : '注 册'
})

const persistAuth = (authData: { token?: string; username?: string; userId?: number }) => {
  localStorage.setItem('token', authData.token || '')
  localStorage.setItem('username', authData.username || '')
  if (authData.userId != null) {
    localStorage.setItem('userId', String(authData.userId))
  }
}

const switchMode = (nextMode: AuthMode) => {
  if (loading.value || mode.value === nextMode) {
    return
  }
  mode.value = nextMode
  errorMsg.value = ''
  successMsg.value = ''
  form.value = nextMode === 'login'
    ? { username: '', password: '' }
    : { username: '', password: '' }
}

const handleSubmit = async () => {
  errorMsg.value = ''
  successMsg.value = ''
  loading.value = true

  try {
    const requestFn = isLogin.value ? login : register
    const res = await requestFn(form.value)
    const authData = res.data

    if (authData?.token) {
      persistAuth(authData)
      successMsg.value = isLogin.value ? '登录成功，正在进入系统...' : '注册成功，正在进入系统...'
      router.push('/comments')
    } else {
      errorMsg.value = res.msg || (isLogin.value ? '登录失败' : '注册失败')
    }
  } catch (e: any) {
    errorMsg.value = e?.message || (isLogin.value ? '登录失败' : '注册失败')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <div class="mode-switch">
        <button
          type="button"
          class="mode-btn"
          :class="{ active: isLogin }"
          @click="switchMode('login')"
        >
          登录
        </button>
        <button
          type="button"
          class="mode-btn"
          :class="{ active: !isLogin }"
          @click="switchMode('register')"
        >
          注册
        </button>
      </div>

      <h1 class="title">评论决策支持系统</h1>
      <p class="subtitle">{{ subtitleText }}</p>

      <form class="form" @submit.prevent="handleSubmit">
        <label class="field">
          <span>用户名</span>
          <input
            v-model.trim="form.username"
            type="text"
            autocomplete="username"
            minlength="3"
            maxlength="32"
            required
          />
        </label>

        <label class="field">
          <span>密码</span>
          <input
            v-model="form.password"
            type="password"
            :autocomplete="isLogin ? 'current-password' : 'new-password'"
            minlength="6"
            maxlength="64"
            required
          />
        </label>

        <p class="hint">{{ isLogin ? '请输入你的账号和密码登录' : '用户名 3-32 位，密码 6-64 位' }}</p>
        <p v-if="errorMsg" class="error">{{ errorMsg }}</p>
        <p v-if="successMsg" class="success">{{ successMsg }}</p>

        <button class="submit" type="submit" :disabled="loading">
          {{ submitText }}
        </button>
      </form>

      <p class="tip">
        {{ isLogin ? '没有账号？点击上方“注册”创建新用户。' : '已有账号？点击上方“登录”直接进入系统。' }}
      </p>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background:
    radial-gradient(circle at top, rgba(59, 130, 246, 0.2), transparent 36%),
    linear-gradient(135deg, #1e293b, #0f172a);
  color: #e5e7eb;
}

.login-card {
  width: 380px;
  padding: 32px 28px;
  border-radius: 18px;
  background: rgba(15, 23, 42, 0.92);
  box-shadow: 0 24px 60px rgba(15, 23, 42, 0.7);
  backdrop-filter: blur(12px);
}

.mode-switch {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  padding: 6px;
  margin-bottom: 20px;
  border-radius: 999px;
  background: rgba(30, 41, 59, 0.9);
}

.mode-btn {
  border: none;
  border-radius: 999px;
  padding: 10px 0;
  background: transparent;
  color: #cbd5e1;
  font-size: 14px;
  cursor: pointer;
  transition: background-color 0.15s ease, color 0.15s ease, transform 0.15s ease;
}

.mode-btn.active {
  background: linear-gradient(135deg, #3b82f6, #2563eb);
  color: #f8fafc;
  box-shadow: 0 12px 26px rgba(37, 99, 235, 0.35);
}

.mode-btn:hover:not(.active) {
  color: #f8fafc;
  transform: translateY(-1px);
}

.title {
  margin: 0 0 8px;
  font-size: 22px;
  font-weight: 600;
  text-align: center;
}

.subtitle {
  margin: 0 0 24px;
  font-size: 13px;
  text-align: center;
  color: #94a3b8;
}

.form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 13px;
}

.field span {
  color: #d1d5db;
}

.field input {
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid #475569;
  background: #020617;
  color: #e5e7eb;
  outline: none;
  font-size: 13px;
}

.field input:focus {
  border-color: #60a5fa;
  box-shadow: 0 0 0 1px rgba(96, 165, 250, 0.4);
}

.hint {
  margin: -4px 0 0;
  font-size: 12px;
  color: #94a3b8;
}

.error {
  margin: 0;
  font-size: 12px;
  color: #fecaca;
}

.success {
  margin: 0;
  font-size: 12px;
  color: #86efac;
}

.submit {
  margin-top: 4px;
  width: 100%;
  padding: 10px 0;
  border: none;
  border-radius: 999px;
  background: linear-gradient(135deg, #3b82f6, #6366f1);
  color: #f8fafc;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  transition: transform 0.1s ease, box-shadow 0.1s ease, opacity 0.1s ease;
}

.submit:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 12px 30px rgba(37, 99, 235, 0.45);
}

.submit:disabled {
  opacity: 0.6;
  cursor: default;
}

.tip {
  margin-top: 16px;
  font-size: 12px;
  text-align: center;
  color: #9ca3af;
}
</style>
