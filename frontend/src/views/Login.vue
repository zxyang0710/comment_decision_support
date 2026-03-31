<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { login, type LoginParams } from '@/api/auth'

const router = useRouter()

const form = ref<LoginParams>({
  username: 'admin',
  password: '123456'
})

const loading = ref(false)
const errorMsg = ref('')

const handleSubmit = async () => {
  errorMsg.value = ''
  loading.value = true
  try {
    const res = await login(form.value)
    // 根据 request.ts 拦截器返回结构，res 直接就是后端 Result 对象
    const loginData = res.data
    if (loginData?.token) {
      localStorage.setItem('token', loginData.token)
      localStorage.setItem('username', loginData.username || '')
      if (loginData.userId != null) {
        localStorage.setItem('userId', String(loginData.userId))
      }
      router.push('/comments') // 登录成功直接去评论页
    } else {
      errorMsg.value = res.msg || '登录失败'
    }
  } catch (e: any) {
    errorMsg.value = e?.message || '登录失败'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <h1 class="title">评论决策支持系统</h1>
      <p class="subtitle">请先登录再进入系统</p>

      <form class="form" @submit.prevent="handleSubmit">
        <label class="field">
          <span>用户名</span>
          <input v-model="form.username" type="text" autocomplete="username" required />
        </label>

        <label class="field">
          <span>密码</span>
          <input
            v-model="form.password"
            type="password"
            autocomplete="current-password"
            required
          />
        </label>

        <p v-if="errorMsg" class="error">{{ errorMsg }}</p>

        <button class="submit" type="submit" :disabled="loading">
          {{ loading ? '登录中...' : '登 录' }}
        </button>
      </form>

      <p class="tip">演示账号：admin / 123456</p>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #1e293b, #0f172a);
  color: #e5e7eb;
}

.login-card {
  width: 360px;
  padding: 32px 28px;
  border-radius: 16px;
  background: rgba(15, 23, 42, 0.9);
  box-shadow: 0 24px 60px rgba(15, 23, 42, 0.7);
  backdrop-filter: blur(12px);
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
  color: #9ca3af;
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
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid #4b5563;
  background: #020617;
  color: #e5e7eb;
  outline: none;
  font-size: 13px;
}

.field input:focus {
  border-color: #60a5fa;
  box-shadow: 0 0 0 1px rgba(96, 165, 250, 0.4);
}

.error {
  margin: 0;
  font-size: 12px;
  color: #fecaca;
}

.submit {
  margin-top: 4px;
  width: 100%;
  padding: 8px 0;
  border: none;
  border-radius: 999px;
  background: linear-gradient(135deg, #3b82f6, #6366f1);
  color: #f9fafb;
  font-size: 14px;
  font-weight: 500;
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

