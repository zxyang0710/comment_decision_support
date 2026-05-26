<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getCommentStats } from '@/api/comment'

const router = useRouter()

const username = localStorage.getItem('username') || '用户'
const modelUpdatedAt = ref('暂未记录')

const animatedTotal = ref(0)
const animatedPositive = ref(0)
const animatedNegative = ref(0)
const animatedNeutral = ref(0)

const stats = ref({
  total: 0,
  positive: 0,
  negative: 0,
  neutral: 0,
  productSuggest: 0,
  serviceSuggest: 0
})

function animateCount(target: number, refVal: { value: number }, duration = 900) {
  const start = performance.now()
  function step(now: number) {
    const progress = Math.min((now - start) / duration, 1)
    const ease = 1 - Math.pow(1 - progress, 3)
    refVal.value = Math.floor(ease * target)
    if (progress < 1) requestAnimationFrame(step)
    else refVal.value = target
  }
  requestAnimationFrame(step)
}

const animateAll = () => {
  animateCount(stats.value.total, animatedTotal)
  animateCount(stats.value.positive, animatedPositive)
  animateCount(stats.value.negative, animatedNegative)
  animateCount(stats.value.neutral, animatedNeutral)
}

const getUserId = () => {
  const userIdStr = localStorage.getItem('userId')
  const userId = userIdStr ? Number(userIdStr) : 0
  return userId || null
}

const loadStats = async () => {
  const userId = getUserId()
  if (!userId) {
    animateAll()
    return
  }

  try {
    const res = await getCommentStats({ userId })
    if (res.data) {
      stats.value = {
        total: Number(res.data.totalCount || 0),
        positive: Number(res.data.positiveCount || 0),
        negative: Number(res.data.negativeCount || 0),
        neutral: Number(res.data.neutralCount || 0),
        productSuggest: Number(res.data.productSuggestCount || 0),
        serviceSuggest: Number(res.data.serviceSuggestCount || 0)
      }
      modelUpdatedAt.value = res.data.lastModelRefreshTime || '暂未记录'
    }
  } catch {
    // keep defaults
  } finally {
    animateAll()
  }
}

onMounted(loadStats)

const quickActions = [
  { label: '上传评论', desc: '导入单条或批量评论数据', route: '/comment/upload', badge: 'Import' },
  { label: '浏览评论', desc: '筛选、搜索、管理全部评论', route: '/comments', badge: 'Review' },
  { label: '综合建议', desc: '查看评论价值分析与建议', route: '/insights', badge: 'Insight' },
  { label: '系统设置', desc: '账户信息与偏好配置', route: '/settings', badge: 'Config' }
]
</script>

<template>
  <div class="home">
    <section class="hero">
      <div class="hero-content">
        <p class="hero-kicker">COMMENT DECISION SUPPORT</p>
        <h1 class="hero-title">你好，{{ username }}</h1>
        <p class="hero-sub">模型最新更新时间：{{ modelUpdatedAt }}</p>
      </div>
      <div class="hero-decor" aria-hidden="true"></div>
    </section>

    <section class="stats-grid">
      <article class="stat-card stat-total">
        <p class="stat-label">评论总数</p>
        <p class="stat-value">{{ animatedTotal.toLocaleString() }}</p>
      </article>

      <article class="stat-card stat-positive">
        <p class="stat-label">正面情感</p>
        <p class="stat-value">{{ animatedPositive.toLocaleString() }}</p>
      </article>

      <article class="stat-card stat-negative">
        <p class="stat-label">负面情感</p>
        <p class="stat-value">{{ animatedNegative.toLocaleString() }}</p>
      </article>

      <article class="stat-card stat-neutral">
        <p class="stat-label">中性评论</p>
        <p class="stat-value">{{ animatedNeutral.toLocaleString() }}</p>
      </article>
    </section>

    <section class="actions-wrap">
      <div class="section-head">
        <h2>快捷入口</h2>
      </div>

      <div class="actions-grid">
        <button
          v-for="action in quickActions"
          :key="action.route"
          class="action-card"
          @click="router.push(action.route)"
        >
          <span class="action-badge">{{ action.badge }}</span>
          <p class="action-title">{{ action.label }}</p>
          <p class="action-desc">{{ action.desc }}</p>
        </button>
      </div>
    </section>
  </div>
</template>

<style scoped>
@import url('https://fonts.googleapis.com/css2?family=Outfit:wght@400;500;600;700&family=Manrope:wght@400;500;700&display=swap');

.home {
  --bg: #f4f6fb;
  --card: #ffffff;
  --line: #e6eaf2;
  --ink: #172033;
  --muted: #66738a;
  --blue: #3f7bff;
  --teal: #0ea5a4;
  --red: #ef4444;
  --amber: #f59e0b;

  padding: 1.25rem;
  display: grid;
  gap: 1rem;
  background: radial-gradient(1000px 360px at 10% -20%, rgba(63, 123, 255, 0.15), transparent 65%),
              radial-gradient(800px 300px at 100% -30%, rgba(245, 158, 11, 0.12), transparent 65%),
              var(--bg);
  min-height: 100%;
  font-family: 'Manrope', sans-serif;
  color: var(--ink);
}

.hero {
  position: relative;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 18px;
  background: linear-gradient(120deg, #f8fbff 0%, #fffaf1 100%);
  padding: 1.5rem;
}

.hero-content {
  position: relative;
  z-index: 1;
}

.hero-kicker {
  margin: 0;
  font-size: 0.74rem;
  letter-spacing: 0.12em;
  font-weight: 700;
  color: var(--blue);
}

.hero-title {
  margin: 0.5rem 0 0;
  font-family: 'Outfit', sans-serif;
  font-weight: 700;
  font-size: clamp(1.45rem, 2.5vw, 2rem);
}

.hero-sub {
  margin: 0.5rem 0 0;
  color: var(--muted);
  font-size: 0.95rem;
}

.hero-decor {
  position: absolute;
  right: -40px;
  bottom: -52px;
  width: 200px;
  height: 200px;
  border-radius: 50%;
  background: radial-gradient(circle at 30% 30%, rgba(63, 123, 255, 0.3), rgba(63, 123, 255, 0));
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.75rem;
}

.stat-card {
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--card);
  padding: 0.9rem 1rem;
  position: relative;
  overflow: hidden;
}

.stat-card::after {
  content: '';
  position: absolute;
  left: 0;
  bottom: 0;
  width: 100%;
  height: 3px;
}

.stat-total::after { background: var(--blue); }
.stat-positive::after { background: var(--teal); }
.stat-negative::after { background: var(--red); }
.stat-neutral::after { background: var(--amber); }

.stat-label {
  margin: 0;
  color: var(--muted);
  font-size: 0.8rem;
}

.stat-value {
  margin: 0.45rem 0 0;
  font-size: 1.6rem;
  line-height: 1;
  font-weight: 700;
  font-family: 'Outfit', sans-serif;
}

.actions-wrap {
  border: 1px solid var(--line);
  border-radius: 18px;
  background: var(--card);
  padding: 1rem;
}

.section-head h2 {
  margin: 0 0 0.75rem;
  font-family: 'Outfit', sans-serif;
  font-size: 1.05rem;
}

.actions-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.7rem;
}

.action-card {
  text-align: left;
  border: 1px solid #e8edf6;
  border-radius: 12px;
  background: linear-gradient(180deg, #ffffff 0%, #fbfcff 100%);
  padding: 0.95rem;
  cursor: pointer;
  transition: transform 0.2s ease, box-shadow 0.2s ease, border-color 0.2s ease;
}

.action-card:hover {
  transform: translateY(-2px);
  border-color: #cddbf7;
  box-shadow: 0 8px 24px rgba(30, 64, 175, 0.12);
}

.action-badge {
  display: inline-block;
  padding: 0.2rem 0.45rem;
  border-radius: 6px;
  font-size: 0.68rem;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: #1d4ed8;
  background: #edf3ff;
}

.action-title {
  margin: 0.6rem 0 0;
  font-size: 1rem;
  font-weight: 700;
}

.action-desc {
  margin: 0.35rem 0 0;
  font-size: 0.84rem;
  color: var(--muted);
}

@media (max-width: 980px) {
  .stats-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 680px) {
  .actions-grid,
  .stats-grid {
    grid-template-columns: 1fr;
  }

  .home {
    padding: 0.9rem;
  }

  .hero,
  .actions-wrap {
    border-radius: 14px;
  }
}
</style>
