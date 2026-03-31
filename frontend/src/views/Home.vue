<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'

const router = useRouter()

// 统计数字动画
const animatedTotal = ref(0)
const animatedPositive = ref(0)
const animatedNegative = ref(0)

// 从 localStorage 拿 userId / username
const username = localStorage.getItem('username') || '用户'

// 模拟首页统计（实际可改为接口请求）
const stats = {
  total: 2847,
  positive: 1923,
  negative: 421,
  neutral: 503,
}

function animateCount(target: number, refVal: { value: number }, duration = 1200) {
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

onMounted(() => {
  setTimeout(() => {
    animateCount(stats.total, animatedTotal)
    animateCount(stats.positive, animatedPositive)
    animateCount(stats.negative, animatedNegative)
  }, 300)
})

const quickActions = [
  { label: '上传评论', desc: '导入单条或批量评论数据', icon: '↑', route: '/comment/upload', accent: '#4f8ef7' },
  { label: '浏览评论', desc: '筛选、搜索、管理全部评论', icon: '≡', route: '/comments', accent: '#34c98a' },
  { label: '综合洞察', desc: '查看评论价值分析与建议', icon: '◎', route: '/insights', accent: '#f7a94f' },
  { label: '系统设置', desc: '账户信息与偏好配置', icon: '⚙', route: '/settings', accent: '#b97ef7' },
]
</script>

<template>
  <div class="home">
    <!-- 顶部欢迎区 -->
    <section class="hero">
      <div class="hero-bg">
        <div class="grid-lines"></div>
        <div class="glow glow-1"></div>
        <div class="glow glow-2"></div>
      </div>
      <div class="hero-content">
        <div class="badge">COMMENT DECISION SUPPORT</div>
        <h1 class="hero-title">
          你好，<span class="highlight">{{ username }}</span>
        </h1>
        <p class="hero-sub">基于 BERT 的评论情感分析与决策支持平台</p>
      </div>
    </section>

    <!-- 数据统计卡片 -->
    <section class="stats-section">
      <div class="stats-grid">
        <div class="stat-card stat-total">
          <div class="stat-icon">📊</div>
          <div class="stat-body">
            <div class="stat-num">{{ animatedTotal.toLocaleString() }}</div>
            <div class="stat-label">评论总数</div>
          </div>
          <div class="stat-bar" style="--pct: 100%; --clr: #4f8ef7"></div>
        </div>
        <div class="stat-card stat-pos">
          <div class="stat-icon">✦</div>
          <div class="stat-body">
            <div class="stat-num">{{ animatedPositive.toLocaleString() }}</div>
            <div class="stat-label">正面情感</div>
          </div>
          <div class="stat-bar" style="--pct: 67.5%; --clr: #34c98a"></div>
        </div>
        <div class="stat-card stat-neg">
          <div class="stat-icon">◈</div>
          <div class="stat-body">
            <div class="stat-num">{{ animatedNegative.toLocaleString() }}</div>
            <div class="stat-label">负面情感</div>
          </div>
          <div class="stat-bar" style="--pct: 14.8%; --clr: #f76f6f"></div>
        </div>
        <div class="stat-card stat-neutral">
          <div class="stat-icon">◇</div>
          <div class="stat-body">
            <div class="stat-num">{{ stats.neutral.toLocaleString() }}</div>
            <div class="stat-label">中性评论</div>
          </div>
          <div class="stat-bar" style="--pct: 17.7%; --clr: #f7a94f"></div>
        </div>
      </div>
    </section>

    <!-- 快捷入口 -->
    <section class="actions-section">
      <div class="section-header">
        <span class="section-line"></span>
        <h2 class="section-title">快速入口</h2>
      </div>
      <div class="actions-grid">
        <div
          v-for="action in quickActions"
          :key="action.route"
          class="action-card"
          :style="{ '--accent': action.accent }"
          @click="router.push(action.route)"
        >
          <div class="action-icon">{{ action.icon }}</div>
          <div class="action-text">
            <div class="action-label">{{ action.label }}</div>
            <div class="action-desc">{{ action.desc }}</div>
          </div>
          <div class="action-arrow">→</div>
        </div>
      </div>
    </section>

    <!-- 底部说明 -->
    <section class="footer-note">
      <p>模型：BERT-base-chinese &nbsp;·&nbsp; 后端：Spring Boot &nbsp;·&nbsp; 预测服务：FastAPI</p>
    </section>
  </div>
</template>

<style scoped>
@import url('https://fonts.googleapis.com/css2?family=Syne:wght@400;600;700;800&family=DM+Sans:wght@300;400;500&display=swap');

/* ── 主题变量（白天模式） ── */
/* 后续加暗色时只需在 .dark .home 里覆盖这些变量即可 */
.home {
  --bg:          #f5f7fb;
  --bg-card:     #ffffff;
  --bg-card-hover: #f9fafе;
  --border:      #e4e8f0;
  --border-hover: #c8d0e0;
  --text-primary: #1a1f2e;
  --text-secondary: #64748b;
  --text-muted:  #a0aabf;
  --accent-blue: #3b7ef8;
  --accent-green: #22c78a;
  --accent-red:  #f05a5a;
  --accent-orange: #f59d3a;
  --accent-purple: #a066f5;
  --glow-opacity: 0.10;
  --grid-opacity: 0.06;
  --shadow:      0 1px 4px rgba(0,0,0,0.06), 0 4px 16px rgba(0,0,0,0.05);
  --shadow-hover: 0 4px 12px rgba(0,0,0,0.10), 0 8px 24px rgba(0,0,0,0.07);

  min-height: 100vh;
  background: var(--bg);
  color: var(--text-primary);
  font-family: 'DM Sans', sans-serif;
  padding-bottom: 3rem;
}

/* ── Hero ── */
.hero {
  position: relative;
  padding: 5rem 3rem 4rem;
  overflow: hidden;
}

.hero-bg {
  position: absolute;
  inset: 0;
  pointer-events: none;
}

.grid-lines {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(59, 126, 248, var(--grid-opacity)) 1px, transparent 1px),
    linear-gradient(90deg, rgba(59, 126, 248, var(--grid-opacity)) 1px, transparent 1px);
  background-size: 48px 48px;
}

.glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(90px);
  opacity: var(--glow-opacity);
}
.glow-1 {
  width: 500px; height: 500px;
  background: #3b7ef8;
  top: -180px; left: -120px;
}
.glow-2 {
  width: 320px; height: 320px;
  background: #a066f5;
  top: -60px; right: 8%;
}

.hero-content {
  position: relative;
  max-width: 800px;
}

.badge {
  display: inline-block;
  font-family: 'Syne', sans-serif;
  font-size: 0.68rem;
  font-weight: 700;
  letter-spacing: 0.18em;
  color: var(--accent-blue);
  border: 1px solid rgba(59, 126, 248, 0.3);
  background: rgba(59, 126, 248, 0.06);
  padding: 0.3rem 0.75rem;
  border-radius: 4px;
  margin-bottom: 1.5rem;
}

.hero-title {
  font-family: 'Syne', sans-serif;
  font-size: clamp(2.2rem, 5vw, 3.5rem);
  font-weight: 800;
  line-height: 1.1;
  margin: 0 0 1rem;
  letter-spacing: -0.02em;
  color: var(--text-primary);
}

.highlight {
  background: linear-gradient(135deg, #3b7ef8, #a066f5);
  -webkit-background-clip: text;
  -webkit-text-fill-color: transparent;
  background-clip: text;
}

.hero-sub {
  font-size: 1rem;
  color: var(--text-secondary);
  font-weight: 300;
  margin: 0;
}

/* ── Stats ── */
.stats-section {
  padding: 0 3rem 3rem;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 1rem;
}

.stat-card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 14px;
  padding: 1.5rem;
  display: flex;
  align-items: center;
  gap: 1rem;
  position: relative;
  overflow: hidden;
  box-shadow: var(--shadow);
  transition: border-color 0.2s, transform 0.2s, box-shadow 0.2s;
}

.stat-card:hover {
  border-color: var(--border-hover);
  transform: translateY(-3px);
  box-shadow: var(--shadow-hover);
}

.stat-icon {
  font-size: 1.4rem;
  opacity: 0.75;
}

.stat-num {
  font-family: 'Syne', sans-serif;
  font-size: 1.8rem;
  font-weight: 700;
  line-height: 1;
  color: var(--text-primary);
}

.stat-label {
  font-size: 0.78rem;
  color: var(--text-muted);
  margin-top: 0.3rem;
  letter-spacing: 0.05em;
}

.stat-bar {
  position: absolute;
  bottom: 0;
  left: 0;
  height: 3px;
  width: var(--pct);
  background: var(--clr);
  border-radius: 0 2px 0 0;
  opacity: 0.7;
}

/* ── Actions ── */
.actions-section {
  padding: 0 3rem;
}

.section-header {
  display: flex;
  align-items: center;
  gap: 1rem;
  margin-bottom: 1.5rem;
}

.section-line {
  display: block;
  width: 28px;
  height: 2px;
  background: var(--accent-blue);
  border-radius: 2px;
}

.section-title {
  font-family: 'Syne', sans-serif;
  font-size: 0.85rem;
  font-weight: 700;
  letter-spacing: 0.1em;
  color: var(--text-muted);
  margin: 0;
  text-transform: uppercase;
}

.actions-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
  gap: 1rem;
}

.action-card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 14px;
  padding: 1.4rem 1.6rem;
  display: flex;
  align-items: center;
  gap: 1.2rem;
  cursor: pointer;
  box-shadow: var(--shadow);
  transition: all 0.2s;
  position: relative;
  overflow: hidden;
}

.action-card::before {
  content: '';
  position: absolute;
  left: 0; top: 0; bottom: 0;
  width: 3px;
  background: var(--accent);
  border-radius: 3px 0 0 3px;
  opacity: 0;
  transition: opacity 0.2s;
}

.action-card:hover {
  border-color: var(--accent);
  transform: translateX(4px);
  box-shadow: var(--shadow-hover);
}

.action-card:hover::before {
  opacity: 1;
}

.action-icon {
  font-size: 1.3rem;
  width: 44px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: color-mix(in srgb, var(--accent) 10%, transparent);
  border-radius: 10px;
  color: var(--accent);
  flex-shrink: 0;
}

.action-label {
  font-family: 'Syne', sans-serif;
  font-size: 0.95rem;
  font-weight: 600;
  color: var(--text-primary);
}

.action-desc {
  font-size: 0.78rem;
  color: var(--text-muted);
  margin-top: 0.25rem;
}

.action-arrow {
  margin-left: auto;
  color: var(--border-hover);
  font-size: 1.1rem;
  transition: color 0.2s, transform 0.2s;
}

.action-card:hover .action-arrow {
  color: var(--accent);
  transform: translateX(3px);
}

/* ── Footer note ── */
.footer-note {
  padding: 3rem 3rem 0;
  text-align: center;
  font-size: 0.75rem;
  color: var(--text-muted);
  letter-spacing: 0.05em;
}
</style>