<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getUserProfile, type UserVO } from '@/api/user'

const route = useRoute()
const router = useRouter()

const navItems = computed(() => [
  { label: '首页', path: '/' },
  { label: '评论上传', path: '/comment/upload' },
  { label: '评论展示', path: '/comments' },
  { label: '综合建议', path: '/insights' },
  { label: '设置', path: '/settings' }
])

const userInfo = ref<UserVO | null>(null)

const loadUser = async () => {
  const s = localStorage.getItem('userId')
  if (s) {
    try {
      const res = await getUserProfile(Number(s))
      userInfo.value = res.data // 修复了之前的错误写法
    } catch { /* ignore */ }
  }
}

const isActive = (path: string) => {
  if (path === '/') return route.path === '/'
  return route.path.startsWith(path)
}

const go = (path: string) => {
  if (route.path !== path) {
    router.push(path)
  }
}

onMounted(() => {
  loadUser()
})
</script>

<template>
  <div class="app-shell">
    <header class="topbar">
      <div class="topbar-inner">
        <div class="brand" @click="go('/')">评论决策支持系统</div>
        <nav class="nav">
          <button
            v-for="item in navItems"
            :key="item.path"
            type="button"
            class="nav-item"
            :class="{ active: isActive(item.path) }"
            @click="go(item.path)"
          >
            {{ item.label }}
          </button>
        </nav>
        
        <div class="user-info" @click="go('/settings')">
          <div class="avatar-circle">
            <img v-if="userInfo?.avatar" :src="userInfo.avatar" alt="avatar" />
            <span v-else>{{ userInfo?.username?.charAt(0) || 'U' }}</span>
          </div>
          <span class="username">{{ userInfo?.username || '用户' }}</span>
        </div>
      </div>
    </header>

    <main class="main">
      <div class="container">
        <router-view />
      </div>
    </main>
  </div>
</template>

<style scoped>
.app-shell {
  min-height: 100vh;
  background: #f6f7fb;
}

.topbar {
  position: sticky;
  top: 0;
  z-index: 100;
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid #e5e7eb;
}

.topbar-inner {
  max-width: 1440px; /* 进一步调大，适应整块界面 */
  margin: 0 auto;
  padding: 8px 32px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 32px;
}

.brand {
  font-size: 20px;
  font-weight: 800;
  color: #2563eb;
  cursor: pointer;
  white-space: nowrap;
}

.nav {
  display: flex;
  gap: 4px;
  flex: 1;
  justify-content: center;
}

.nav-item {
  padding: 10px 20px;
  border: none;
  border-radius: 12px;
  background: transparent;
  font-size: 15px;
  font-weight: 600;
  color: #4b5563;
  cursor: pointer;
  transition: all 0.2s;
}

.nav-item:hover {
  background: #f3f4f6;
  color: #111827;
}

.nav-item.active {
  background: #eff6ff;
  color: #2563eb;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 12px;
  cursor: pointer;
  padding: 6px 12px;
  border-radius: 999px;
  transition: background 0.2s;
}

.user-info:hover {
  background: #f3f4f6;
}

.avatar-circle {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: #2563eb;
  color: white;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  font-size: 16px;
  font-weight: bold;
}

.avatar-circle img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.username {
  font-size: 15px;
  font-weight: 600;
  color: #374151;
}

.main {
  padding: 32px 0;
}

.container {
  max-width: 1440px; /* 同步调大 */
  margin: 0 auto;
  padding: 0 32px;
}
</style>
