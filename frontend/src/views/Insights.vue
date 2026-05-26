<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getAccountAdvice } from '@/api/comment'
import type { AccountAdviceResult, ActionCard, TopicInsight } from '@/types/api/comment'

const loading = ref(false)
const errorMsg = ref('')

const advice = ref<AccountAdviceResult>({
  conclusion: '',
  riskLevel: 'low',
  negativeRatio: 0,
  sampleSize: 0,
  topRiskTopics: [],
  topicInsights: [],
  trend: {
    direction: 'flat',
    last7dNegativeRatio: 0,
    last30dNegativeRatio: 0,
    delta: 0,
    last7dSampleSize: 0,
    last30dSampleSize: 0
  },
  improvementSuggestions: [],
  actionCards: [],
  modelName: '',
  suggestionSource: 'fallback',
  updatedAt: ''
})

const scoreReadableChinese = (text: string) => {
  if (!text) return Number.MIN_SAFE_INTEGER
  const cjkCount = (text.match(/[\u3400-\u9fff]/g) || []).length
  const badMarker = (text.match(/[ÃÂâ�]/g) || []).length
  const weirdLatin = (text.match(/[\u00c0-\u017f]/g) || []).length
  return cjkCount * 3 - badMarker * 6 - weirdLatin
}

const repairMojibake = (text?: string | null) => {
  if (!text) return ''
  let best = text
  let bestScore = scoreReadableChinese(text)

  const latin1Candidate = (() => {
    try {
      const bytes = Uint8Array.from(Array.from(text).map((ch) => ch.charCodeAt(0) & 0xff))
      return new TextDecoder('utf-8').decode(bytes)
    } catch {
      return text
    }
  })()
  const latin1Score = scoreReadableChinese(latin1Candidate)
  if (latin1Score > bestScore) {
    best = latin1Candidate
  }
  return best
}

const normalizeAdvice = (raw: AccountAdviceResult): AccountAdviceResult => {
  const normalizedTopics = (raw.topicInsights || []).map((item) => ({
    ...item,
    topic: repairMojibake(item.topic),
    examples: (item.examples || []).map((x) => repairMojibake(x))
  }))
  const normalizedTopRisk = (raw.topRiskTopics || []).map((item) => ({
    ...item,
    topic: repairMojibake(item.topic)
  }))
  const normalizedSuggestions = (raw.improvementSuggestions || []).map((s) => repairMojibake(s))
  const normalizedActions = (raw.actionCards || []).map((card) => ({
    ...card,
    action: repairMojibake(card.action),
    expectedImpact: repairMojibake(card.expectedImpact),
    ownerRole: repairMojibake(card.ownerRole)
  }))

  return {
    ...raw,
    conclusion: repairMojibake(raw.conclusion),
    topRiskTopics: normalizedTopRisk,
    topicInsights: normalizedTopics,
    improvementSuggestions: normalizedSuggestions,
    actionCards: normalizedActions
  }
}

const getUserId = () => {
  const userIdStr = localStorage.getItem('userId')
  const userId = userIdStr ? Number(userIdStr) : 0
  return userId || null
}

const negativeRatioPct = computed(() => `${((advice.value.negativeRatio || 0) * 100).toFixed(1)}%`)
const sampleSizeLabel = computed(() => `${advice.value.sampleSize || 0} 条`)

const riskLevelLabel = computed(() => {
  const level = advice.value.riskLevel || 'low'
  if (level === 'high') return '高风险'
  if (level === 'medium') return '中风险'
  return '低风险'
})

const sourceLabel = computed(() => {
  const source = advice.value.suggestionSource
  if (source === 'gpt' || source === 'llm') return 'GPT'
  if (source === 'local') return '本地模型'
  return '规则'
})
const sourceDetail = computed(() => {
  if (advice.value.suggestionSource !== 'fallback' && advice.value.modelName) {
    return `${sourceLabel.value} / ${advice.value.modelName}`
  }
  return sourceLabel.value
})

const trendDirectionLabel = computed(() => {
  const s7 = advice.value.trend?.last7dSampleSize || 0
  const s30 = advice.value.trend?.last30dSampleSize || 0
  if (s7 === 0 || s30 === 0) return '样本不足'

  const direction = advice.value.trend?.direction || 'flat'
  if (direction === 'up') return '上升'
  if (direction === 'down') return '下降'
  return '持平'
})

const trendDeltaText = computed(() => `${Math.abs((advice.value.trend?.delta || 0) * 100).toFixed(1)} 个百分点`)

const trendClass = computed(() => {
  const direction = advice.value.trend?.direction || 'flat'
  if (direction === 'up') return 'trend-up'
  if (direction === 'down') return 'trend-down'
  return 'trend-flat'
})

const topicRows = computed<TopicInsight[]>(() => {
  if (advice.value.topicInsights?.length) {
    return advice.value.topicInsights
  }
  return (advice.value.topRiskTopics || []).map((item) => ({
    topic: item.topic,
    count: item.count,
    ratio: item.ratio || 0,
    examples: []
  }))
})

const actionRows = computed<ActionCard[]>(() => {
  if (advice.value.actionCards?.length) {
    return advice.value.actionCards
  }
  return (advice.value.improvementSuggestions || []).slice(0, 3).map((item, idx) => ({
    priority: `P${idx + 1}`,
    action: repairMojibake(item),
    expectedImpact: '预计可降低部分高频负面反馈。',
    ownerRole: idx === 0 ? '客服' : idx === 1 ? '产品' : '运营'
  }))
})

const loadAdvice = async (forceRefresh = false) => {
  const userId = getUserId()
  if (!userId) {
    errorMsg.value = '缺少 userId，请重新登录后再试。'
    return
  }
  loading.value = true
  errorMsg.value = ''
  try {
    const res = await getAccountAdvice({ userId, forceRefresh })
    if (res.data) {
      advice.value = { ...advice.value, ...normalizeAdvice(res.data) }
    }
  } catch (e: any) {
    errorMsg.value = e?.message || '加载综合建议失败'
  } finally {
    loading.value = false
  }
}

onMounted(() => loadAdvice(false))
</script>

<template>
  <div class="insights-page">
    <section class="hero-card">
      <div>
        <p class="eyebrow">ACCOUNT INSIGHTS</p>
        <h1>账号级综合建议</h1>
      </div>
      <div class="controls">
        <button @click="loadAdvice(true)" :disabled="loading">
          {{ loading ? '加载中...' : '刷新建议' }}
        </button>
      </div>
    </section>

    <p v-if="errorMsg" class="error">{{ errorMsg }}</p>

    <section class="panel summary">
      <h2>结论</h2>
      <p class="conclusion">{{ advice.conclusion || '暂无结论' }}</p>
      <div class="summary-grid">
        <div class="metric">
          <span class="metric-label">风险等级</span>
          <strong class="metric-value">{{ riskLevelLabel }}</strong>
        </div>
        <div class="metric">
          <span class="metric-label">负面占比</span>
          <strong class="metric-value">{{ negativeRatioPct }}</strong>
        </div>
        <div class="metric">
          <span class="metric-label">样本量</span>
          <strong class="metric-value">{{ sampleSizeLabel }}</strong>
        </div>
        <div class="metric">
          <span class="metric-label">建议来源</span>
          <strong class="metric-value">{{ sourceDetail }}</strong>
        </div>
        <div class="metric metric-wide">
          <span class="metric-label">更新时间</span>
          <strong class="metric-value">{{ advice.updatedAt || '-' }}</strong>
        </div>
      </div>
    </section>

    <section class="grid">
      <article class="panel">
        <h2>原因</h2>
        <div class="trend-box" :class="trendClass">
          <p class="trend-title">
            近7天 vs 近30天：<strong>{{ trendDirectionLabel }}</strong>
          </p>
          <p class="trend-sub">
            近7天负面率 {{ ((advice.trend?.last7dNegativeRatio || 0) * 100).toFixed(1) }}% ，样本 {{ advice.trend?.last7dSampleSize || 0 }} 条；
          </p>
          <p class="trend-sub">
            近30天负面率 {{ ((advice.trend?.last30dNegativeRatio || 0) * 100).toFixed(1) }}% ，样本 {{ advice.trend?.last30dSampleSize || 0 }} 条，差值 {{ trendDeltaText }}
          </p>
        </div>

        <ul v-if="topicRows.length" class="topic-list">
          <li v-for="item in topicRows" :key="item.topic">
            <div class="topic-head">
              <span class="topic-name">{{ item.topic }}</span>
              <strong>{{ item.count }} 次 · {{ ((item.ratio || 0) * 100).toFixed(1) }}%</strong>
            </div>
            <p v-for="(example, idx) in item.examples?.slice(0, 2) || []" :key="`${item.topic}-${idx}`" class="example">
              例{{ idx + 1 }}：{{ example }}
            </p>
          </li>
        </ul>
        <p v-else class="empty">暂无可用风险主题</p>
      </article>

      <article class="panel">
        <h2>动作</h2>
        <div v-if="actionRows.length" class="action-list">
          <div v-for="card in actionRows" :key="card.priority" class="action-card">
            <div class="action-top">
              <span class="priority">{{ card.priority }}</span>
            </div>
            <p class="action-text">{{ card.action }}</p>
          </div>
        </div>
        <p v-else class="empty">暂无动作建议</p>
      </article>
    </section>
  </div>
</template>

<style scoped>
@import url('https://fonts.googleapis.com/css2?family=Archivo:wght@500;700&family=IBM+Plex+Sans:wght@400;500;600&display=swap');

.insights-page {
  --bg: #f5f7fb;
  --card: #ffffff;
  --line: #e5e7ee;
  --ink: #1b2230;
  --muted: #667085;
  --accent: #0f766e;
  --warn-soft: #fff2f0;

  min-height: 100%;
  display: grid;
  gap: 1rem;
  padding: 1rem;
  background:
    radial-gradient(900px 300px at 0% -15%, rgba(15, 118, 110, 0.16), transparent 65%),
    radial-gradient(700px 250px at 100% -20%, rgba(249, 115, 22, 0.1), transparent 65%),
    var(--bg);
  font-family: 'IBM Plex Sans', sans-serif;
  color: var(--ink);
}

.hero-card {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
  border: 1px solid var(--line);
  border-radius: 16px;
  background: var(--card);
  padding: 1rem 1.2rem;
}

.eyebrow {
  margin: 0;
  color: var(--accent);
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.08em;
}

h1 {
  margin: 0.25rem 0 0;
  font-family: 'Archivo', sans-serif;
  font-size: 1.45rem;
}

.sub {
  margin: 0.45rem 0 0;
  color: var(--muted);
}

.controls {
  display: flex;
  align-items: center;
  gap: 0.55rem;
}

.controls select,
.controls button {
  height: 34px;
  border-radius: 9px;
  border: 1px solid var(--line);
  padding: 0 0.8rem;
  background: #fff;
  font-family: inherit;
}

.controls button {
  background: #0f766e;
  color: #fff;
  border-color: #0f766e;
  cursor: pointer;
}

.controls button:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.error {
  margin: 0;
  color: #b42318;
  background: #fff5f4;
  border: 1px solid #ffd2cf;
  border-radius: 10px;
  padding: 0.6rem 0.75rem;
}

.panel {
  min-width: 0;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--card);
  padding: 1rem;
}

.panel h2 {
  margin: 0;
  font-family: 'Archivo', sans-serif;
  font-size: 1.02rem;
}

.summary {
  background: linear-gradient(150deg, #ffffff 0%, #f0fbf9 100%);
}

.conclusion {
  margin: 0.65rem 0 0;
  line-height: 1.55;
  font-size: 0.98rem;
}

.summary-grid {
  margin-top: 0.8rem;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.65rem;
}

.metric {
  border: 1px solid #e7ebf2;
  border-radius: 10px;
  padding: 0.55rem 0.65rem;
  background: #fff;
  min-width: 0;
}

.metric-wide {
  grid-column: span 2;
}

.metric-label {
  display: block;
  font-size: 0.78rem;
  color: var(--muted);
}

.metric-value {
  margin-top: 0.2rem;
  display: block;
  font-size: 1.02rem;
  overflow-wrap: anywhere;
}

.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.9rem;
}

.trend-box {
  margin-top: 0.75rem;
  border-radius: 10px;
  border: 1px solid #dde4ef;
  padding: 0.6rem 0.7rem;
}

.trend-up {
  background: var(--warn-soft);
  border-color: #ffc7c3;
}

.trend-down {
  background: #edfcf6;
  border-color: #b9efd8;
}

.trend-flat {
  background: #f8fafc;
}

.trend-title {
  margin: 0;
}

.trend-sub {
  margin: 0.35rem 0 0;
  font-size: 0.86rem;
  color: #334155;
}

.topic-list {
  list-style: none;
  margin: 0.85rem 0 0;
  padding: 0;
  display: grid;
  gap: 0.55rem;
}

.topic-list li {
  border: 1px solid #e7ebf2;
  border-radius: 10px;
  padding: 0.5rem 0.6rem;
}

.topic-head {
  display: flex;
  justify-content: space-between;
  gap: 0.8rem;
}

.topic-name {
  font-weight: 600;
}

.example {
  margin: 0.35rem 0 0;
  color: #475569;
  font-size: 0.86rem;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.action-list {
  margin-top: 0.8rem;
  display: grid;
  gap: 0.65rem;
  min-width: 0;
}

.action-card {
  min-width: 0;
  border: 1px solid #e7ebf2;
  border-radius: 11px;
  padding: 0.65rem;
  background: #fff;
  overflow: hidden;
}

.action-top {
  display: flex;
  align-items: center;
  gap: 0.4rem;
}

.priority {
  display: inline-block;
  font-family: 'Archivo', sans-serif;
  font-weight: 700;
  color: #fff;
  background: #0f766e;
  border-radius: 999px;
  font-size: 0.8rem;
  padding: 0.14rem 0.6rem;
}

.action-text {
  margin: 0.45rem 0 0;
  line-height: 1.55;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.empty {
  margin: 0.7rem 0 0;
  color: var(--muted);
}

@media (max-width: 900px) {
  .summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .metric-wide {
    grid-column: auto;
  }
}

@media (max-width: 780px) {
  .grid {
    grid-template-columns: 1fr;
  }
}
</style>
