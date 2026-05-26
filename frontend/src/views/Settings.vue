<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  getUserProfile,
  updateUserPassword,
  updateUserProfile,
  type UpdatePasswordParams,
  type UpdateProfileParams,
  type UserVO
} from '@/api/user'
import axios from 'axios'

const router = useRouter()

const loadingProfile = ref(false)
const savingProfile = ref(false)
const savingPassword = ref(false)

const profileError = ref('')
const profileSuccess = ref('')
const passwordError = ref('')
const passwordSuccess = ref('')
const weightSuccess = ref('')
const weightError = ref('')

const user = ref<UserVO | null>(null)

const formProfile = ref({ username: '', avatar: '', gender: 0 as 0 | 1 | 2 })
const formPassword = ref({ oldPassword: '', newPassword: '' })

type WeightConfig = {
  wEmotion: number; wProduct: number; wService: number
  wLike: number; wTime: number; t: number
}

const recommendedWeights: WeightConfig = {
  wEmotion: 0.25, wProduct: 0.2, wService: 0.2,
  wLike: 0.25, wTime: 0.1, t: 90
}

const weights = ref<WeightConfig>({ ...recommendedWeights })

let isBalancing = false
const balanceLast = () => {
  if (isBalancing) return
  isBalancing = true
  const sum4 = Number(weights.value.wEmotion || 0) + Number(weights.value.wProduct || 0)
    + Number(weights.value.wService || 0) + Number(weights.value.wLike || 0)
  if (sum4 > 1) {
    weights.value.wTime = 0
    weightError.value = '前四项之和已超过 1，请调整后再保存'
  } else {
    weights.value.wTime = Number((1 - sum4).toFixed(4))
    weightError.value = ''
  }
  isBalancing = false
}

watch(() => [weights.value.wEmotion, weights.value.wProduct, weights.value.wService, weights.value.wLike],
  () => balanceLast(), { deep: true })

const getUserId = () => { const s = localStorage.getItem('userId'); return s ? Number(s) : null }
const normalizeGender = (v: unknown): 0 | 1 | 2 => {
  const n = Number(v)
  if (n === 1 || n === 2) return n
  return 0
}

const loadWeights = () => {
  const raw = localStorage.getItem('valueWeights')
  if (!raw) return
  try {
    const p = JSON.parse(raw)
    weights.value = {
      wEmotion: Number(p.wEmotion ?? recommendedWeights.wEmotion),
      wProduct: Number(p.wProduct ?? recommendedWeights.wProduct),
      wService: Number(p.wService ?? recommendedWeights.wService),
      wLike: Number(p.wLike ?? recommendedWeights.wLike),
      wTime: Number(p.wTime ?? recommendedWeights.wTime),
      t: Number(p.t ?? recommendedWeights.t)
    }
  } catch { /* ignore */ }
}

const loadProfile = async () => {
  const userId = getUserId()
  if (!userId) { router.push('/login'); return }
  loadingProfile.value = true
  try {
    const res = await getUserProfile(userId)
    if (!res.data) throw new Error('empty profile data')
    user.value = res.data
    formProfile.value.username = res.data.username || ''
    formProfile.value.avatar = res.data.avatar || ''
    formProfile.value.gender = normalizeGender(res.data.gender)
  } catch (e: any) {
    profileError.value = '加载失败：' + (e.message || '网络异常')
  } finally {
    loadingProfile.value = false
  }
}

const fileInputRef = ref<HTMLInputElement | null>(null)
const triggerFileInput = () => fileInputRef.value?.click()

const handleAvatarUpload = async (e: Event) => {
  const file = (e.target as HTMLInputElement).files?.[0]
  if (!file) return
  const formData = new FormData()
  formData.append('file', file)
  try {
    profileSuccess.value = '正在上传头像...'
    const res = await axios.post('/dev-api/upload', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
    if (res.data.code === 1) {
      formProfile.value.avatar = res.data.data
      profileSuccess.value = '头像上传成功'
    } else {
      profileError.value = '头像上传失败：' + res.data.msg
    }
  } catch (e: any) {
    profileError.value = '上传出错：' + e.message
  }
}

const submitProfile = async () => {
  profileError.value = ''; profileSuccess.value = ''
  const userId = getUserId(); if (!userId) return
  savingProfile.value = true
  try {
    await updateUserProfile({
      userId,
      username: formProfile.value.username,
      avatar: formProfile.value.avatar,
      gender: normalizeGender(formProfile.value.gender)
    })
    profileSuccess.value = '资料修改成功'
    localStorage.setItem('username', formProfile.value.username)
    await loadProfile()
  } catch (e: any) { profileError.value = e.message || '修改失败' }
  finally { savingProfile.value = false }
}

const submitPassword = async () => {
  passwordError.value = ''; passwordSuccess.value = ''
  const userId = getUserId(); if (!userId) return
  if (!formPassword.value.oldPassword || !formPassword.value.newPassword) {
    passwordError.value = '请填写完整密码信息'; return
  }
  savingPassword.value = true
  try {
    await updateUserPassword({ userId, oldPassword: formPassword.value.oldPassword, newPassword: formPassword.value.newPassword })
    passwordSuccess.value = '密码已更新'
    formPassword.value.oldPassword = ''; formPassword.value.newPassword = ''
  } catch (e: any) { passwordError.value = e.message || '原密码错误或修改失败' }
  finally { savingPassword.value = false }
}

const resetWeights = () => { weights.value = { ...recommendedWeights }; weightSuccess.value = '已恢复推荐设置' }
const saveWeights = () => { localStorage.setItem('valueWeights', JSON.stringify(weights.value)); weightSuccess.value = '权重保存成功' }
const logout = () => { localStorage.clear(); router.push('/login') }

// 权重总和可视化
const weightTotal = computed(() =>
  Number(weights.value.wEmotion) + Number(weights.value.wProduct) +
  Number(weights.value.wService) + Number(weights.value.wLike) + Number(weights.value.wTime)
)

const weightItems = computed(() => [
  { key: 'wEmotion', label: '情感倾向', color: '#22c78a', icon: '◉' },
  { key: 'wProduct', label: '商品建议', color: '#3b7ef8', icon: '◈' },
  { key: 'wService', label: '服务建议', color: '#a066f5', icon: '◇' },
  { key: 'wLike',    label: '点赞认可', color: '#f59d3a', icon: '◆' },
  { key: 'wTime',    label: '时间价值', color: '#94a3b8', icon: '◎' },
])

onMounted(() => { loadWeights(); loadProfile() })
</script>

<template>
  <div class="settings-page">

    <!-- 页头 -->
    <div class="page-header">
      <div>
        <h1 class="page-title">系统设置</h1>
        <p class="page-sub">管理账号信息与分析偏好</p>
      </div>
      <div class="header-actions">
        <button class="btn-ghost" @click="router.push('/comments')">
          <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M9 2L4 7l5 5" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>
          返回列表
        </button>
        <button class="btn-danger" @click="logout">
          <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M5 7h6M9 5l2 2-2 2M6 4V3a1 1 0 00-1-1H3a1 1 0 00-1 1v8a1 1 0 001 1h2a1 1 0 001-1v-1" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/></svg>
          退出登录
        </button>
      </div>
    </div>

    <div class="layout">

      <!-- 左列 -->
      <div class="col-left">

        <!-- 个人资料卡 -->
        <div class="card">
          <div class="card-title-row">
            <span class="card-icon" style="background:#eef4ff; color:#3b7ef8">👤</span>
            <h2 class="card-title">个人资料</h2>
          </div>

          <div v-if="loadingProfile" class="loading-skeleton">
            <div class="skel skel-circle"></div>
            <div class="skel-lines"><div class="skel skel-line"></div><div class="skel skel-line short"></div></div>
          </div>

          <div v-else class="profile-body">
            <!-- 头像 -->
            <div class="avatar-area" @click="triggerFileInput">
              <div class="avatar-ring">
                <img v-if="formProfile.avatar" :src="formProfile.avatar" class="avatar-img" alt="avatar" />
                <div v-else class="avatar-empty">
                  <svg width="28" height="28" viewBox="0 0 28 28" fill="none"><circle cx="14" cy="10" r="5" stroke="#94a3b8" stroke-width="1.5"/><path d="M4 24c0-5.5 4.5-9 10-9s10 3.5 10 9" stroke="#94a3b8" stroke-width="1.5" stroke-linecap="round"/></svg>
                </div>
                <div class="avatar-overlay">
                  <svg width="18" height="18" viewBox="0 0 18 18" fill="none"><path d="M9 3v12M3 9h12" stroke="white" stroke-width="1.6" stroke-linecap="round"/></svg>
                </div>
              </div>
              <div class="avatar-hint">点击更换头像</div>
            </div>
            <input ref="fileInputRef" type="file" accept="image/*" style="display:none" @change="handleAvatarUpload" />

            <p class="register-time">
              <svg width="12" height="12" viewBox="0 0 12 12" fill="none"><circle cx="6" cy="6" r="5" stroke="#a0aabf" stroke-width="1.2"/><path d="M6 3.5v2.8l1.5 1.5" stroke="#a0aabf" stroke-width="1.2" stroke-linecap="round"/></svg>
              注册于 {{ user?.registerTime?.slice(0, 10) || '—' }}
            </p>

            <div class="field-group">
              <label class="field-label">用户名</label>
              <input v-model="formProfile.username" class="field-input" type="text" placeholder="设置你的用户名" />
            </div>

            <div class="field-group">
              <label class="field-label">性别</label>
              <div class="gender-group">
                <label class="gender-opt" :class="{ active: formProfile.gender === 1 }">
                  <input type="radio" v-model="formProfile.gender" :value="1" /> 男
                </label>
                <label class="gender-opt" :class="{ active: formProfile.gender === 2 }">
                  <input type="radio" v-model="formProfile.gender" :value="2" /> 女
                </label>
                <label class="gender-opt" :class="{ active: formProfile.gender === 0 }">
                  <input type="radio" v-model="formProfile.gender" :value="0" /> 不填
                </label>
              </div>
            </div>

            <transition name="msg">
              <div v-if="profileError" class="msg-bar msg-error">{{ profileError }}</div>
            </transition>
            <transition name="msg">
              <div v-if="profileSuccess" class="msg-bar msg-success">{{ profileSuccess }}</div>
            </transition>

            <button class="btn-primary" :disabled="savingProfile" @click="submitProfile">
              <span v-if="savingProfile" class="spinner spinner-white"></span>
              {{ savingProfile ? '保存中…' : '保存资料' }}
            </button>
          </div>
        </div>

        <!-- 安全设置卡 -->
        <div class="card">
          <div class="card-title-row">
            <span class="card-icon" style="background:#fff7ed; color:#f59d3a">🔒</span>
            <h2 class="card-title">安全设置</h2>
          </div>

          <div class="field-group">
            <label class="field-label">当前密码</label>
            <input v-model="formPassword.oldPassword" class="field-input" type="password" placeholder="请输入原密码" />
          </div>
          <div class="field-group">
            <label class="field-label">新密码</label>
            <input v-model="formPassword.newPassword" class="field-input" type="password" placeholder="请输入新密码" />
          </div>

          <transition name="msg">
            <div v-if="passwordError" class="msg-bar msg-error">{{ passwordError }}</div>
          </transition>
          <transition name="msg">
            <div v-if="passwordSuccess" class="msg-bar msg-success">{{ passwordSuccess }}</div>
          </transition>

          <button class="btn-primary" :disabled="savingPassword" @click="submitPassword">
            <span v-if="savingPassword" class="spinner spinner-white"></span>
            {{ savingPassword ? '修改中…' : '确认修改密码' }}
          </button>
        </div>

      </div>

      <!-- 右列：权重配置 -->
      <div class="col-right">
        <div class="card card-tall">
          <div class="card-title-row">
            <span class="card-icon" style="background:#f5f0ff; color:#a066f5">⚖️</span>
            <div>
              <h2 class="card-title">价值权重配置</h2>
              <p class="card-sub">调整前四项，时间价值自动补齐至总和 1.0</p>
            </div>
            <button class="btn-link" style="margin-left:auto" @click="resetWeights">恢复推荐</button>
          </div>

          <!-- 总和可视化 -->
          <div class="weight-total-bar">
            <div
              v-for="item in weightItems"
              :key="item.key"
              class="weight-seg"
              :style="{ width: (weights[item.key as keyof WeightConfig] as number * 100) + '%', background: item.color }"
              :title="item.label"
            ></div>
          </div>
          <div class="weight-legend">
            <div v-for="item in weightItems" :key="item.key" class="legend-item">
              <span class="legend-dot" :style="{ background: item.color }"></span>
              <span class="legend-label">{{ item.label }}</span>
              <span class="legend-pct">{{ ((weights[item.key as keyof WeightConfig] as number) * 100).toFixed(1) }}%</span>
            </div>
          </div>

          <!-- 滑块 -->
          <div class="weight-sliders">
            <div v-for="item in weightItems.slice(0, 4)" :key="item.key" class="slider-row">
              <div class="slider-meta">
                <span class="slider-label">
                  <span class="slider-dot" :style="{ background: item.color }"></span>
                  {{ item.label }}
                </span>
                <span class="slider-val">{{ ((weights[item.key as keyof WeightConfig] as number) * 100).toFixed(1) }}%</span>
              </div>
              <div class="slider-track-wrap">
                <input
                  v-model.number="(weights as any)[item.key]"
                  type="range" min="0" max="1" step="0.01"
                  class="slider"
                  :style="{ '--clr': item.color, '--pct': ((weights[item.key as keyof WeightConfig] as number) * 100) + '%' }"
                />
              </div>
            </div>

            <!-- 时间价值只读 -->
            <div class="slider-row slider-readonly">
              <div class="slider-meta">
                <span class="slider-label">
                  <span class="slider-dot" style="background:#94a3b8"></span>
                  时间价值 <span class="badge-auto">自动</span>
                </span>
                <span class="slider-val">{{ (weights.wTime * 100).toFixed(1) }}%</span>
              </div>
              <div class="slider-track-wrap">
                <div class="slider-readonly-bar">
                  <div class="slider-readonly-fill" :style="{ width: (weights.wTime * 100) + '%' }"></div>
                </div>
              </div>
            </div>

            <!-- 时效常数 T -->
            <div class="t-row">
              <label class="field-label">时效衰减常数 T（天）</label>
              <div class="t-input-wrap">
                <input v-model.number="weights.t" class="field-input t-input" type="number" min="1" />
                <span class="t-hint">评论发布后约 {{ weights.t }} 天时间价值衰减至 37%</span>
              </div>
            </div>
          </div>

          <transition name="msg">
            <div v-if="weightError" class="msg-bar msg-error">{{ weightError }}</div>
          </transition>
          <transition name="msg">
            <div v-if="weightSuccess" class="msg-bar msg-success">{{ weightSuccess }}</div>
          </transition>

          <button class="btn-primary" :disabled="!!weightError" @click="saveWeights">保存权重配置</button>
        </div>
      </div>

    </div>
  </div>
</template>

<style scoped>
@import url('https://fonts.googleapis.com/css2?family=Syne:wght@600;700&family=DM+Sans:wght@300;400;500&display=swap');

.settings-page {
  --bg:           #f5f7fb;
  --bg-card:      #ffffff;
  --border:       #e4e8f0;
  --border-hover: #c8d0e0;
  --text-primary: #1a1f2e;
  --text-secondary:#64748b;
  --text-muted:   #a0aabf;
  --accent-blue:  #3b7ef8;
  --accent-green: #22c78a;
  --accent-red:   #f05a5a;
  --accent-orange:#f59d3a;
  --accent-purple:#a066f5;
  --shadow:       0 1px 4px rgba(0,0,0,0.06), 0 4px 16px rgba(0,0,0,0.05);
  --radius:       16px;

  max-width: 1100px;
  margin: 0 auto;
  padding: 2rem 1.5rem 4rem;
  font-family: 'DM Sans', sans-serif;
  color: var(--text-primary);
}

/* ── 页头 ── */
.page-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  margin-bottom: 2rem;
  flex-wrap: wrap;
  gap: 1rem;
}
.page-title {
  font-family: 'Syne', sans-serif;
  font-size: 1.6rem;
  font-weight: 700;
  margin: 0 0 2px;
  letter-spacing: -0.02em;
}
.page-sub { font-size: 0.82rem; color: var(--text-muted); margin: 0; }

.header-actions { display: flex; gap: 0.6rem; align-items: center; }

.btn-ghost {
  display: flex; align-items: center; gap: 0.4rem;
  padding: 0.5rem 1rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 0.82rem;
  cursor: pointer;
  box-shadow: var(--shadow);
  transition: all 0.18s;
}
.btn-ghost:hover { border-color: var(--accent-blue); color: var(--accent-blue); }

.btn-danger {
  display: flex; align-items: center; gap: 0.4rem;
  padding: 0.5rem 1rem;
  border: 1px solid #fecaca;
  border-radius: 10px;
  background: #fff5f5;
  color: var(--accent-red);
  font-size: 0.82rem;
  cursor: pointer;
  transition: all 0.18s;
}
.btn-danger:hover { background: #fee2e2; }

/* ── 布局 ── */
.layout {
  display: grid;
  grid-template-columns: 340px 1fr;
  gap: 1.25rem;
  align-items: start;
}
@media (max-width: 768px) { .layout { grid-template-columns: 1fr; } }

.col-left { display: flex; flex-direction: column; gap: 1.25rem; }
.col-right { display: flex; flex-direction: column; }

/* ── 卡片 ── */
.card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 1.5rem;
  box-shadow: var(--shadow);
}
.card-tall { height: 100%; box-sizing: border-box; }

.card-title-row {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  margin-bottom: 1.25rem;
}
.card-icon {
  width: 34px; height: 34px;
  border-radius: 9px;
  display: flex; align-items: center; justify-content: center;
  font-size: 1rem;
  flex-shrink: 0;
}
.card-title {
  font-family: 'Syne', sans-serif;
  font-size: 1rem;
  font-weight: 700;
  margin: 0;
  color: var(--text-primary);
}
.card-sub { font-size: 0.75rem; color: var(--text-muted); margin: 2px 0 0; }

/* ── 骨架屏 ── */
.loading-skeleton { display: flex; gap: 1rem; align-items: center; padding: 0.5rem 0; }
.skel { background: linear-gradient(90deg, #f0f3f8 25%, #e4e8f0 50%, #f0f3f8 75%); background-size: 200% 100%; animation: shimmer 1.2s infinite; border-radius: 6px; }
.skel-circle { width: 56px; height: 56px; border-radius: 50%; flex-shrink: 0; }
.skel-lines { flex: 1; display: flex; flex-direction: column; gap: 8px; }
.skel-line { height: 12px; }
.skel-line.short { width: 60%; }
@keyframes shimmer { to { background-position: -200% 0; } }

/* ── 头像 ── */
.profile-body { display: flex; flex-direction: column; gap: 1rem; }
.avatar-area { display: flex; flex-direction: column; align-items: center; gap: 0.4rem; cursor: pointer; }
.avatar-ring {
  width: 80px; height: 80px;
  border-radius: 50%;
  border: 2px solid var(--border);
  position: relative; overflow: hidden;
  transition: border-color 0.2s;
}
.avatar-area:hover .avatar-ring { border-color: var(--accent-blue); }
.avatar-img { width: 100%; height: 100%; object-fit: cover; }
.avatar-empty {
  width: 100%; height: 100%;
  background: #f1f4f9;
  display: flex; align-items: center; justify-content: center;
}
.avatar-overlay {
  position: absolute; inset: 0;
  background: rgba(59, 126, 248, 0.55);
  display: flex; align-items: center; justify-content: center;
  opacity: 0; transition: opacity 0.2s;
}
.avatar-area:hover .avatar-overlay { opacity: 1; }
.avatar-hint { font-size: 0.75rem; color: var(--text-muted); }

.register-time {
  display: flex; align-items: center; gap: 0.35rem;
  font-size: 0.75rem; color: var(--text-muted);
  margin: -0.25rem 0 0.25rem;
  justify-content: center;
}

/* ── 表单 ── */
.field-group { display: flex; flex-direction: column; gap: 0.45rem; }
.field-label { font-size: 0.8rem; font-weight: 500; color: var(--text-secondary); }

.field-input {
  width: 100%; box-sizing: border-box;
  padding: 0.6rem 0.85rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  font-size: 0.87rem;
  font-family: 'DM Sans', sans-serif;
  color: var(--text-primary);
  background: #fafbfd;
  outline: none;
  transition: border-color 0.18s, box-shadow 0.18s;
}
.field-input:focus {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px rgba(59,126,248,0.1);
  background: #fff;
}

.gender-group { display: flex; gap: 0.5rem; }
.gender-opt {
  display: flex; align-items: center; gap: 0.4rem;
  padding: 0.4rem 0.85rem;
  border: 1px solid var(--border);
  border-radius: 8px;
  font-size: 0.82rem;
  cursor: pointer;
  transition: all 0.18s;
  color: var(--text-secondary);
}
.gender-opt input { display: none; }
.gender-opt.active {
  border-color: var(--accent-blue);
  background: #eef4ff;
  color: var(--accent-blue);
  font-weight: 500;
}

/* ── 按钮 ── */
.btn-primary {
  display: flex; align-items: center; justify-content: center; gap: 0.5rem;
  width: 100%;
  padding: 0.65rem 1.25rem;
  background: var(--accent-blue);
  color: #fff;
  border: none;
  border-radius: 10px;
  font-size: 0.88rem;
  font-family: 'DM Sans', sans-serif;
  font-weight: 500;
  cursor: pointer;
  box-shadow: 0 2px 8px rgba(59,126,248,0.25);
  transition: all 0.18s;
  margin-top: 0.25rem;
}
.btn-primary:hover:not(:disabled) { background: #2b6ee8; transform: translateY(-1px); box-shadow: 0 4px 12px rgba(59,126,248,0.35); }
.btn-primary:disabled { opacity: 0.5; cursor: not-allowed; transform: none; }

.btn-link {
  background: none; border: none;
  color: var(--accent-blue);
  font-size: 0.8rem; font-family: 'DM Sans', sans-serif;
  cursor: pointer; padding: 0;
  white-space: nowrap;
}
.btn-link:hover { text-decoration: underline; }

/* ── 消息 ── */
.msg-bar {
  display: flex; align-items: center; gap: 0.5rem;
  padding: 0.55rem 0.85rem;
  border-radius: 8px;
  font-size: 0.8rem;
}
.msg-error  { background: #fff2f2; color: #c0392b; border: 1px solid #fecaca; }
.msg-success{ background: #f0fdf8; color: #166534; border: 1px solid #bbf7d0; }
.msg-enter-active, .msg-leave-active { transition: all 0.2s ease; }
.msg-enter-from, .msg-leave-to { opacity: 0; transform: translateY(-4px); }

/* ── Spinner ── */
.spinner { display: inline-block; width: 12px; height: 12px; border: 2px solid rgba(255,255,255,0.3); border-top-color: #fff; border-radius: 50%; animation: spin 0.7s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }

/* ── 权重可视化 ── */
.weight-total-bar {
  display: flex;
  height: 10px;
  border-radius: 999px;
  overflow: hidden;
  background: #f1f4f9;
  margin-bottom: 0.75rem;
  gap: 2px;
}
.weight-seg { height: 100%; border-radius: 999px; transition: width 0.3s ease; min-width: 2px; }

.weight-legend {
  display: flex; flex-wrap: wrap; gap: 0.5rem 1.25rem;
  margin-bottom: 1.5rem;
}
.legend-item { display: flex; align-items: center; gap: 0.35rem; font-size: 0.75rem; color: var(--text-secondary); }
.legend-dot { width: 8px; height: 8px; border-radius: 50%; flex-shrink: 0; }
.legend-pct { font-weight: 600; color: var(--text-primary); margin-left: 2px; }

/* ── 滑块 ── */
.weight-sliders { display: flex; flex-direction: column; gap: 1.1rem; margin-bottom: 1.25rem; }

.slider-row { display: flex; flex-direction: column; gap: 0.35rem; }
.slider-meta { display: flex; justify-content: space-between; align-items: center; }
.slider-label { display: flex; align-items: center; gap: 0.4rem; font-size: 0.82rem; color: var(--text-secondary); }
.slider-dot { width: 8px; height: 8px; border-radius: 50%; flex-shrink: 0; }
.slider-val { font-size: 0.82rem; font-weight: 600; color: var(--text-primary); }

.slider-track-wrap { position: relative; }

.slider {
  -webkit-appearance: none;
  appearance: none;
  width: 100%;
  height: 5px;
  border-radius: 999px;
  background: linear-gradient(to right, var(--clr) var(--pct), #e4e8f0 var(--pct));
  outline: none;
  cursor: pointer;
  transition: background 0.1s;
}
.slider::-webkit-slider-thumb {
  -webkit-appearance: none;
  width: 16px; height: 16px;
  border-radius: 50%;
  background: var(--clr);
  border: 2px solid #fff;
  box-shadow: 0 1px 4px rgba(0,0,0,0.15);
  cursor: pointer;
  transition: transform 0.15s;
}
.slider::-webkit-slider-thumb:hover { transform: scale(1.15); }

.slider-readonly .slider-meta { opacity: 0.65; }
.slider-readonly-bar {
  height: 5px;
  background: #e4e8f0;
  border-radius: 999px;
  overflow: hidden;
}
.slider-readonly-fill {
  height: 100%;
  background: #94a3b8;
  border-radius: 999px;
  transition: width 0.3s ease;
}

.badge-auto {
  font-size: 0.65rem;
  padding: 0.1em 0.45em;
  background: #f1f4f9;
  color: var(--text-muted);
  border-radius: 4px;
  font-weight: 500;
  margin-left: 2px;
}

/* ── T 输入 ── */
.t-row { display: flex; flex-direction: column; gap: 0.45rem; padding-top: 0.5rem; border-top: 1px solid var(--border); }
.t-input-wrap { display: flex; align-items: center; gap: 0.75rem; }
.t-input { max-width: 100px; }
.t-hint { font-size: 0.75rem; color: var(--text-muted); }
</style>
