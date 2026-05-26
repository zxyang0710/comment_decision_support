<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { batchDeleteComment, listComment, listCommentByValue, submitFeedback } from '@/api/comment'
import type { CommentFeedbackParams, CommentQueryParams, CommentVO, KeywordSpan } from '@/types/api/comment'

const router = useRouter()

const loading = ref(false)
const errorMsg = ref('')
const successMsg = ref('')
const comments = ref<CommentVO[]>([])
const rowKeywords = ref<Record<number, KeywordSpan[]>>({})
const total = ref(0)
const jumpPage = ref<number | string>('')

const query = ref<Required<CommentQueryParams>>({
  pageNum: 1,
  pageSize: 10,
  userId: 0,
  emotionLabel: undefined as any,
  productLabel: undefined as any,
  serviceLabel: undefined as any,
  content: '',
  likeCountMin: undefined as any,
  likeCountMax: undefined as any,
  publishDateStart: '',
  publishDateEnd: '',
  sortMode: 'value'
})

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / query.value.pageSize)))

const selectedIds = ref<number[]>([])
const isAllSelected = computed(() => comments.value.length > 0 && selectedIds.value.length === comments.value.length)
const toggleSelectAll = () => {
  isAllSelected.value ? (selectedIds.value = []) : (selectedIds.value = comments.value.map(c => c.id))
}

const getUserId = () => {
  const s = localStorage.getItem('userId')
  return s ? Number(s) : null
}

const emotionMap: Record<number, { label: string; cls: string }> = {
  0: { label: '正向', cls: 'tag-pos' },
  1: { label: '中性', cls: 'tag-neu' },
  2: { label: '负向', cls: 'tag-neg' }
}

type HighlightPiece = { text: string; cls: '' | 'kw-product' | 'kw-service' }
type EditableKeyword = { text: string; type: 'PRODUCT' | 'SERVICE' }

const normalizeKeywords = (keywords?: KeywordSpan[]) => {
  if (!keywords?.length) return [] as KeywordSpan[]
  const uniq: KeywordSpan[] = []
  const seen = new Set<string>()
  for (const k of keywords) {
    if (!k || typeof k.start !== 'number' || typeof k.end !== 'number') continue
    if (k.start < 0 || k.end <= k.start) continue
    const type = String(k.type || '').toUpperCase()
    if (type !== 'PRODUCT' && type !== 'SERVICE') continue
    const key = `${k.start}-${k.end}-${type}`
    if (seen.has(key)) continue
    seen.add(key)
    uniq.push({ ...k, type })
  }
  return uniq.sort((a, b) => a.start - b.start || b.end - a.end)
}

const buildHighlightPieces = (content: string, keywords?: KeywordSpan[]): HighlightPiece[] => {
  if (!content) return [{ text: '', cls: '' }]
  const normalized = normalizeKeywords(keywords)
  if (!normalized.length) return [{ text: content, cls: '' }]

  const pieces: HighlightPiece[] = []
  let cursor = 0
  for (const kw of normalized) {
    if (kw.start < cursor || kw.start > content.length) continue
    const end = Math.min(kw.end, content.length)
    if (cursor < kw.start) pieces.push({ text: content.slice(cursor, kw.start), cls: '' })
    pieces.push({ text: content.slice(kw.start, end), cls: kw.type === 'PRODUCT' ? 'kw-product' : 'kw-service' })
    cursor = end
  }
  if (cursor < content.length) pieces.push({ text: content.slice(cursor), cls: '' })
  return pieces.length ? pieces : [{ text: content, cls: '' }]
}

const getContentPieces = (item: CommentVO) => {
  const kw = rowKeywords.value[item.id] || item.keywords || []
  return buildHighlightPieces(item.content || '', kw)
}

const normalizeCommentRows = (rows: any[]): CommentVO[] => {
  if (!Array.isArray(rows)) return []
  const toNumOrUndef = (v: any): number | undefined => {
    if (v === null || v === undefined || v === '') return undefined
    const n = Number(v)
    return Number.isNaN(n) ? undefined : n
  }
  return rows.map((r: any) => ({
    id: Number(r?.id ?? 0),
    userId: toNumOrUndef(r?.userId ?? r?.user_id),
    content: String(r?.content ?? r?.text ?? r?.commentContent ?? ''),
    emotionLabel: toNumOrUndef(r?.emotionLabel ?? r?.emotion_label ?? r?.emotion),
    productLabel: toNumOrUndef(r?.productLabel ?? r?.product_label ?? r?.product),
    serviceLabel: toNumOrUndef(r?.serviceLabel ?? r?.service_label ?? r?.service),
    likeCount: toNumOrUndef(r?.likeCount ?? r?.like_count) ?? 0,
    publishTime: String(r?.publishTime ?? r?.publish_time ?? ''),
    keywords: (r?.keywords || []) as KeywordSpan[]
  }))
}

const normalizeRanges = () => {
  const min = query.value.likeCountMin
  const max = query.value.likeCountMax
  if (min != null && max != null && min !== (undefined as any) && max !== (undefined as any) && Number(min) > Number(max)) {
    query.value.likeCountMin = Number(max) as any
    query.value.likeCountMax = Number(min) as any
  }
}

const loadData = async () => {
  const userId = getUserId()
  if (!userId) {
    router.push('/login')
    return
  }
  query.value.userId = userId
  loading.value = true
  errorMsg.value = ''
  rowKeywords.value = {}
  selectedIds.value = []

  try {
    let res
    if (query.value.sortMode === 'value') {
      const rawWeights = localStorage.getItem('valueWeights')
      let weightParams = {}
      if (rawWeights) {
        try {
          const w = JSON.parse(rawWeights)
          weightParams = { wEmotion: w.wEmotion, wProduct: w.wProduct, wService: w.wService, wLike: w.wLike, wTime: w.wTime, t: w.t }
        } catch {
          // ignore invalid local config
        }
      }
      res = await listCommentByValue({ ...query.value, ...weightParams } as any)
    } else {
      res = await listComment(query.value)
    }

    if (res.data) {
      total.value = res.data.total
      comments.value = normalizeCommentRows((res.data.rows || []) as any[])
    }
  } catch (e: any) {
    errorMsg.value = e?.message || '加载失败'
  } finally {
    loading.value = false
  }
}

const handleSearch = () => {
  normalizeRanges()
  query.value.pageNum = 1
  loadData()
}

const resetQuery = () => {
  query.value = {
    pageNum: 1,
    pageSize: query.value.pageSize,
    userId: getUserId() || 0,
    emotionLabel: undefined as any,
    productLabel: undefined as any,
    serviceLabel: undefined as any,
    content: '',
    likeCountMin: undefined as any,
    likeCountMax: undefined as any,
    publishDateStart: '',
    publishDateEnd: '',
    sortMode: 'value'
  }
  loadData()
}

const onJump = () => {
  const v = Number(jumpPage.value)
  if (!v || Number.isNaN(v)) return
  let t = Math.floor(v)
  if (t < 1) t = 1
  if (t > totalPages.value) t = totalPages.value
  query.value.pageNum = t
  jumpPage.value = ''
  loadData()
}

const handleBatchDelete = async () => {
  if (!selectedIds.value.length) return
  if (!confirm(`确定要删除选中的 ${selectedIds.value.length} 条评论吗？`)) return
  const userId = getUserId()
  if (!userId) return
  try {
    await batchDeleteComment({ userId, ids: selectedIds.value })
    successMsg.value = `已删除 ${selectedIds.value.length} 条评论`
    setTimeout(() => (successMsg.value = ''), 2500)
    if (comments.value.length === selectedIds.value.length && query.value.pageNum > 1) query.value.pageNum--
    loadData()
  } catch (e: any) {
    errorMsg.value = e?.message || '删除失败'
  }
}

const sortModes = [
  { key: 'value', label: '价值优先' },
  { key: 'emotion', label: '负向优先' },
  { key: 'product', label: '商品建议' },
  { key: 'service', label: '服务建议' },
  { key: 'likes', label: '点赞量' },
  { key: 'time', label: '最新发布' }
]

const setSortMode = (mode: any) => {
  query.value.sortMode = mode
  handleSearch()
}

const feedbackVisible = ref(false)
const feedbackSubmitting = ref(false)
const feedbackErrorMsg = ref('')
const feedbackTarget = ref<CommentVO | null>(null)
const feedbackForm = ref<{
  emotionLabel?: number
  productLabel?: number
  serviceLabel?: number
  reason: string
  keywords: EditableKeyword[]
}>({
  emotionLabel: undefined,
  productLabel: undefined,
  serviceLabel: undefined,
  reason: '',
  keywords: []
})

const openFeedback = (item: CommentVO) => {
  feedbackErrorMsg.value = ''
  feedbackTarget.value = item
  const preset = normalizeKeywords(rowKeywords.value[item.id] || item.keywords || [])
  feedbackForm.value = {
    emotionLabel: item.emotionLabel,
    productLabel: item.productLabel,
    serviceLabel: item.serviceLabel,
    reason: '',
    keywords: preset.map(k => ({ text: k.text, type: (String(k.type).toUpperCase() as any) || 'PRODUCT' }))
  }
  feedbackVisible.value = true
}

const closeFeedback = () => {
  if (feedbackSubmitting.value) return
  feedbackErrorMsg.value = ''
  feedbackVisible.value = false
  feedbackTarget.value = null
}

const addKeywordRow = () => {
  feedbackErrorMsg.value = ''
  feedbackForm.value.keywords.push({ text: '', type: 'PRODUCT' })
}

const removeKeywordRow = (idx: number) => {
  feedbackErrorMsg.value = ''
  feedbackForm.value.keywords.splice(idx, 1)
}

const locateFeedbackKeywords = (content: string, input: EditableKeyword[]) => {
  const misses: string[] = []
  const out: KeywordSpan[] = []
  let cursor = 0
  for (const row of input) {
    const text = String(row.text || '').trim()
    if (!text) continue
    const type = String(row.type || 'PRODUCT').toUpperCase() === 'SERVICE' ? 'SERVICE' : 'PRODUCT'
    let idx = content.indexOf(text, Math.max(0, cursor))
    if (idx < 0) {
      idx = content.indexOf(text)
    }
    if (idx < 0) {
      misses.push(text)
      continue
    }
    const start = idx
    const end = idx + text.length
    cursor = end
    if (end > content.length) continue
    out.push({ text: content.slice(start, end), start, end, type })
  }
  return { keywords: normalizeKeywords(out), misses }
}

const normalizeFeedbackKeywords = (content: string, input: EditableKeyword[]): KeywordSpan[] => {
  return locateFeedbackKeywords(content, input).keywords
}

const isSameKeywordSet = (a: KeywordSpan[], b: KeywordSpan[]) => {
  if (a.length !== b.length) return false
  for (let i = 0; i < a.length; i++) {
    const x = a[i]
    const y = b[i]
    if (!x || !y) return false
    if (x.start !== y.start || x.end !== y.end || String(x.type).toUpperCase() !== String(y.type).toUpperCase()) {
      return false
    }
  }
  return true
}

const getFeedbackPreviewPieces = () => {
  const target = feedbackTarget.value
  if (!target) return [{ text: '', cls: '' }] as HighlightPiece[]
  const content = target.content || ''
  const keywords = locateFeedbackKeywords(content, feedbackForm.value.keywords).keywords
  return buildHighlightPieces(content, keywords)
}

const submitFeedbackForm = async () => {
  const userId = getUserId()
  const target = feedbackTarget.value
  if (!userId || !target) return

  feedbackErrorMsg.value = ''
  const located = locateFeedbackKeywords(target.content || '', feedbackForm.value.keywords)
  if (located.misses.length) {
    const missText = located.misses.slice(0, 3).join('、')
    feedbackErrorMsg.value = `关键词未在原文中出现：${missText}${located.misses.length > 3 ? ' 等' : ''}`
    return
  }
  const keywords = located.keywords

  const originKeywords = normalizeKeywords(rowKeywords.value[target.id] || target.keywords || [])
  const labelsUnchanged =
    Number(feedbackForm.value.emotionLabel) === Number(target.emotionLabel) &&
    Number(feedbackForm.value.productLabel) === Number(target.productLabel) &&
    Number(feedbackForm.value.serviceLabel) === Number(target.serviceLabel)
  const keywordsUnchanged = isSameKeywordSet(keywords, originKeywords)
  const reasonText = (feedbackForm.value.reason || '').trim()
  if (labelsUnchanged && keywordsUnchanged && !reasonText) {
    feedbackErrorMsg.value = '反馈内容与原标注一致，请修改后再提交'
    return
  }

  const payload: CommentFeedbackParams = {
    userId,
    commentId: target.id,
    emotionLabel: feedbackForm.value.emotionLabel,
    productLabel: feedbackForm.value.productLabel,
    serviceLabel: feedbackForm.value.serviceLabel,
    keywords,
    reason: reasonText || undefined
  }

  feedbackSubmitting.value = true
  try {
    const res = await submitFeedback(payload)
    const idx = comments.value.findIndex(c => c.id === target.id)
    if (idx >= 0) {
      const row = comments.value[idx]
      if (row) {
        row.emotionLabel = payload.emotionLabel
        row.productLabel = payload.productLabel
        row.serviceLabel = payload.serviceLabel
      }
      rowKeywords.value[target.id] = keywords
    }

    if (res.data?.learnTriggered) {
      successMsg.value = `反馈已提交，并已触发自动学习（批次 ${res.data.batchId || '-'}）`
    } else {
      successMsg.value = `反馈已提交，待学习数 ${res.data?.pendingCount ?? '-'} / 阈值 ${res.data?.threshold ?? '-'}`
    }
    setTimeout(() => (successMsg.value = ''), 3500)
    feedbackVisible.value = false
    feedbackTarget.value = null
  } catch (e: any) {
    feedbackErrorMsg.value = e?.message || '提交反馈失败'
  } finally {
    feedbackSubmitting.value = false
  }
}

onMounted(loadData)
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h1 class="page-title">评论管理</h1>
        <p class="page-sub">共 <strong>{{ total }}</strong> 条记录</p>
      </div>
      <div class="header-actions">
        <button class="btn-del" :class="{ 'btn-del-active': selectedIds.length > 0 }" :disabled="selectedIds.length === 0" @click="handleBatchDelete">删除{{ selectedIds.length > 0 ? ` (${selectedIds.length})` : '' }}</button>
        <button class="btn-primary" @click="router.push('/comment/upload')">提交评论</button>
      </div>
    </div>

    <transition name="msg"><div v-if="successMsg" class="msg-bar msg-success">{{ successMsg }}</div></transition>
    <transition name="msg"><div v-if="errorMsg" class="msg-bar msg-error">{{ errorMsg }}</div></transition>

    <div class="filter-card">
      <div class="filter-grid">
        <div class="field-group">
          <label class="field-label">情感倾向</label>
          <select v-model="query.emotionLabel" class="field-select">
            <option :value="undefined">全部</option>
            <option :value="0">正向</option>
            <option :value="1">中性</option>
            <option :value="2">负向</option>
          </select>
        </div>
        <div class="field-group">
          <label class="field-label">商品建议</label>
          <select v-model="query.productLabel" class="field-select">
            <option :value="undefined">全部</option>
            <option :value="1">有建议</option>
            <option :value="0">无建议</option>
          </select>
        </div>
        <div class="field-group">
          <label class="field-label">服务建议</label>
          <select v-model="query.serviceLabel" class="field-select">
            <option :value="undefined">全部</option>
            <option :value="1">有建议</option>
            <option :value="0">无建议</option>
          </select>
        </div>
        <div class="field-group">
          <label class="field-label">关键词</label>
          <input v-model="query.content" class="field-input" type="text" placeholder="搜索评论内容" @keydown.enter="handleSearch" />
        </div>
        <div class="field-group">
          <label class="field-label">发布日期</label>
          <div class="range-row">
            <input v-model="query.publishDateStart" class="field-input" type="date" />
            <span class="range-sep">-</span>
            <input v-model="query.publishDateEnd" class="field-input" type="date" />
          </div>
        </div>
        <div class="field-group field-like-range">
          <label class="field-label">点赞区间</label>
          <div class="range-row">
            <input v-model.number="query.likeCountMin" class="field-input" type="number" placeholder="最小" @keydown.enter="handleSearch" />
            <span class="range-sep">-</span>
            <input v-model.number="query.likeCountMax" class="field-input" type="number" placeholder="最大" @keydown.enter="handleSearch" />
          </div>
        </div>
      </div>

      <div class="filter-footer">
        <div class="sort-tabs">
          <button v-for="s in sortModes" :key="s.key" class="sort-tab" :class="{ active: query.sortMode === s.key }" @click="setSortMode(s.key)">{{ s.label }}</button>
        </div>
        <div class="filter-actions">
          <button class="btn-ghost" @click="resetQuery">重置</button>
          <button class="btn-primary" @click="handleSearch">筛选</button>
        </div>
      </div>
    </div>

    <div class="table-card">
      <div v-if="loading" class="loading-overlay"><div class="spin-ring"></div></div>
      <div class="table-scroll">
        <table class="data-table">
          <thead>
            <tr>
              <th class="th-check"><input type="checkbox" :checked="isAllSelected" @change="toggleSelectAll" /></th>
              <th>评论内容</th>
              <th class="th-center">情感</th>
              <th class="th-center">商品建议</th>
              <th class="th-center">服务建议</th>
              <th class="th-center">点赞</th>
              <th class="th-center">发布时间</th>
              <th class="th-center">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in comments" :key="item.id" :class="{ 'row-selected': selectedIds.includes(item.id) }">
              <td><input type="checkbox" v-model="selectedIds" :value="item.id" /></td>
              <td class="td-content">
                <template v-for="(part, idx) in getContentPieces(item)" :key="`${item.id}-${idx}`">
                  <span :class="part.cls">{{ part.text }}</span>
                </template>
              </td>
              <td class="th-center"><span class="tag" :class="item.emotionLabel == null ? 'tag-unknown' : emotionMap[item.emotionLabel]?.cls">{{ item.emotionLabel == null ? '-' : (emotionMap[item.emotionLabel]?.label ?? item.emotionLabel) }}</span></td>
              <td class="th-center"><span class="tag" :class="item.productLabel === 1 ? 'tag-product-yes' : 'tag-no'">{{ item.productLabel === 1 ? '有建议' : '无建议' }}</span></td>
              <td class="th-center"><span class="tag" :class="item.serviceLabel === 1 ? 'tag-service-yes' : 'tag-no'">{{ item.serviceLabel === 1 ? '有建议' : '无建议' }}</span></td>
              <td class="th-center">{{ item.likeCount ?? 0 }}</td>
              <td class="th-center">{{ item.publishTime ?? '-' }}</td>
              <td class="th-center"><button class="btn-ghost" @click="openFeedback(item)">反馈修正</button></td>
            </tr>
            <tr v-if="!loading && comments.length === 0"><td colspan="8" class="td-empty">暂无数据</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <button class="p-btn" :disabled="query.pageNum <= 1" @click="query.pageNum--; loadData()">上一页</button>
        <span class="page-indicator">{{ query.pageNum }} / {{ totalPages }}</span>
        <button class="p-btn" :disabled="query.pageNum >= totalPages" @click="query.pageNum++; loadData()">下一页</button>
        <input v-model="jumpPage" class="jump-input" type="number" min="1" :max="totalPages" @keydown.enter="onJump" />
        <button class="p-btn" @click="onJump">跳转</button>
      </div>
    </div>

    <div v-if="feedbackVisible" class="modal-mask" @click.self="closeFeedback">
      <div class="modal-card">
        <h3 class="modal-title">反馈修正</h3>
        <p class="modal-sub">评论 ID：{{ feedbackTarget?.id }}</p>
        <div class="origin-comment" v-if="feedbackTarget?.content">
          <div class="origin-title">原评论内容</div>
          <div class="origin-body">
            <template v-for="(part, idx) in getFeedbackPreviewPieces()" :key="`fb-${feedbackTarget?.id}-${idx}`">
              <span :class="part.cls">{{ part.text }}</span>
            </template>
          </div>
        </div>

        <div class="modal-grid">
          <div>
            <label class="modal-label">情感倾向</label>
            <select v-model="feedbackForm.emotionLabel" class="field-select"><option :value="0">正向</option><option :value="1">中性</option><option :value="2">负向</option></select>
          </div>
          <div>
            <label class="modal-label">商品建议</label>
            <select v-model="feedbackForm.productLabel" class="field-select"><option :value="1">有建议</option><option :value="0">无建议</option></select>
          </div>
          <div>
            <label class="modal-label">服务建议</label>
            <select v-model="feedbackForm.serviceLabel" class="field-select"><option :value="1">有建议</option><option :value="0">无建议</option></select>
          </div>
        </div>

        <div class="kw-editor">
          <div class="kw-head">
            <strong>关键词标注</strong>
            <button class="btn-ghost" @click="addKeywordRow">新增关键词</button>
          </div>
          <p class="kw-tip">只需填写关键词文本，系统会在评论中自动定位位置。</p>
          <div v-if="feedbackErrorMsg" class="modal-error">{{ feedbackErrorMsg }}</div>
          <div v-for="(kw, idx) in feedbackForm.keywords" :key="idx" class="kw-row">
            <input v-model="kw.text" class="field-input" placeholder="关键词文本" />
            <select v-model="kw.type" class="field-select"><option value="PRODUCT">商品建议</option><option value="SERVICE">服务建议</option></select>
            <button class="btn-del" @click="removeKeywordRow(idx)">删除</button>
          </div>
        </div>

        <label class="modal-label">可选备注</label>
        <textarea v-model="feedbackForm.reason" class="field-input reason-input" rows="4" placeholder="请填写补充说明（可选）" />

        <div class="modal-actions">
          <button class="btn-ghost" @click="closeFeedback">取消</button>
          <button class="btn-primary" :disabled="feedbackSubmitting" @click="submitFeedbackForm">{{ feedbackSubmitting ? '提交中...' : '提交反馈' }}</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.page {
  --bg-card: #fff;
  --line: #e5eaf2;
  --text-1: #172033;
  --text-2: #6a768e;
  --blue: #3a7cf7;
  --blue-2: #edf3ff;
  --red: #ef4444;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.page-header { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 8px; }
.page-title { margin: 0; font-size: 24px; color: var(--text-1); }
.page-sub { margin: 4px 0 0; color: var(--text-2); }
.header-actions { display: flex; gap: 8px; }

.btn-primary, .btn-ghost, .btn-del, .p-btn {
  border-radius: 10px;
  border: 1px solid var(--line);
  padding: 8px 12px;
  cursor: pointer;
}
.btn-primary { background: var(--blue); border-color: var(--blue); color: #fff; }
.btn-ghost, .p-btn { background: #fff; color: #334155; }
.btn-del { background: #fff1f2; color: #be123c; border-color: #fecdd3; }
.btn-del-active { box-shadow: 0 0 0 2px rgba(239, 68, 68, 0.16); }

.msg-bar { border-radius: 10px; padding: 10px 12px; }
.msg-success { background: #ecfdf5; color: #065f46; border: 1px solid #bbf7d0; }
.msg-error { background: #fff1f2; color: #9f1239; border: 1px solid #fecdd3; }

.filter-card, .table-card { background: var(--bg-card); border: 1px solid var(--line); border-radius: 14px; }
.filter-card { padding: 12px; }
.filter-grid { display: grid; grid-template-columns: repeat(4, minmax(180px, 1fr)); gap: 10px; }
.field-group { display: flex; flex-direction: column; gap: 6px; }
.field-like-range { grid-column: span 2; }
.field-label { color: #475569; font-size: 12px; font-weight: 600; }
.field-select, .field-input {
  border: 1px solid #d4dce9;
  border-radius: 10px;
  padding: 8px 10px;
  font-size: 14px;
  color: #0f172a;
  background: #fff;
}
.field-select:focus, .field-input:focus {
  outline: none;
  border-color: #93c5fd;
  box-shadow: 0 0 0 3px rgba(59, 130, 246, 0.12);
}
.range-row { display: flex; align-items: center; gap: 8px; }
.range-sep { color: #64748b; }

.filter-footer { margin-top: 10px; display: flex; justify-content: space-between; align-items: center; gap: 8px; flex-wrap: wrap; }
.sort-tabs { display: flex; gap: 8px; flex-wrap: wrap; }
.sort-tab { border: 1px solid var(--line); background: #fff; color: #475569; padding: 6px 10px; border-radius: 20px; cursor: pointer; }
.sort-tab.active { background: var(--blue-2); color: var(--blue); border-color: #bfdbfe; }
.filter-actions { display: flex; gap: 8px; }

.table-card { position: relative; overflow: hidden; }
.table-scroll { overflow: auto; }
.data-table { width: 100%; border-collapse: collapse; }
.data-table th, .data-table td { border-bottom: 1px solid #eef2f7; padding: 10px; }
.data-table th { background: #f3f7ff; color: #334155; font-size: 12px; }
.data-table td { background: #fff; color: #1f2937; }
.data-table tbody tr:hover td { background: #f8fbff; }
.th-center { text-align: center; }
.td-content { line-height: 1.75; max-width: 420px; color: #0f172a; font-weight: 500; }
.data-table tbody tr.row-selected td { background: #eef4ff; }

.kw-product { background: rgba(58, 124, 247, 0.18); color: #1d4ed8; border-radius: 4px; padding: 0 2px; }
.kw-service { background: rgba(124, 58, 237, 0.18); color: #6d28d9; border-radius: 4px; padding: 0 2px; }

.tag { border-radius: 999px; padding: 2px 8px; font-size: 12px; display: inline-block; }
.tag-pos { background: #ecfdf5; color: #059669; }
.tag-neu { background: #fff7ed; color: #d97706; }
.tag-neg { background: #fef2f2; color: #dc2626; }
.tag-product-yes { background: #eff6ff; color: #2563eb; }
.tag-service-yes { background: #f5f3ff; color: #7c3aed; }
.tag-no, .tag-unknown { background: #f3f4f6; color: #94a3b8; }

.td-empty { text-align: center; color: #64748b; padding: 26px; }
.pager { display: flex; align-items: center; justify-content: center; gap: 8px; padding: 12px; }
.page-indicator { color: #0f172a; font-weight: 500; letter-spacing: 0.02em; }
.jump-input { width: 80px; border: 1px solid var(--line); border-radius: 10px; padding: 6px 8px; }

.loading-overlay { position: absolute; inset: 0; display: grid; place-items: center; background: rgba(255, 255, 255, 0.72); }
.spin-ring { width: 30px; height: 30px; border: 3px solid #dbe5f5; border-top-color: var(--blue); border-radius: 50%; animation: spin .8s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }

.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, .52); display: flex; align-items: center; justify-content: center; padding: 12px; z-index: 60; }
.modal-card {
  width: min(920px, 96vw);
  max-height: 90vh;
  overflow: auto;
  background: #f8fbff;
  border: 1px solid #dbe7f8;
  border-radius: 14px;
  padding: 16px;
}
.modal-title { margin: 0; color: #0f172a; }
.modal-sub { margin: 6px 0 12px; color: #475569; font-weight: 500; }
.modal-label { display: inline-block; margin-bottom: 6px; color: #334155; font-size: 13px; font-weight: 600; }
.modal-grid { display: grid; grid-template-columns: repeat(3, minmax(180px, 1fr)); gap: 10px; }

.origin-comment {
  border: 1px solid #d6e4ff;
  background: #f5f9ff;
  border-radius: 12px;
  padding: 10px;
  margin-bottom: 12px;
}
.origin-title {
  font-size: 13px;
  font-weight: 700;
  color: #1e3a8a;
  margin-bottom: 6px;
}
.origin-body {
  color: #0f172a;
  line-height: 1.7;
  font-size: 14px;
}

.kw-editor {
  margin: 12px 0;
  border: 1px solid #93c5fd;
  border-radius: 12px;
  padding: 10px;
  background: #eff6ff;
}
.kw-head { display: flex; justify-content: space-between; align-items: center; }
.kw-head strong { color: #1e3a8a; }
.kw-tip { margin: 8px 0; font-size: 12px; color: #1e40af; }
.modal-error {
  margin: 6px 0 2px;
  padding: 8px 10px;
  border: 1px solid #fecaca;
  background: #fff1f2;
  color: #9f1239;
  border-radius: 8px;
  font-size: 13px;
}
.kw-row { margin-top: 8px; display: grid; grid-template-columns: 2fr 1fr auto; gap: 8px; }

.reason-input {
  width: 100%;
  display: block;
  margin-top: 6px;
  resize: vertical;
  min-height: 96px;
  box-sizing: border-box;
  background: #fff;
}

.modal-actions { margin-top: 14px; display: flex; justify-content: flex-end; gap: 8px; }

.msg-enter-active, .msg-leave-active { transition: all .2s ease; }
.msg-enter-from, .msg-leave-to { opacity: 0; transform: translateY(-5px); }

@media (max-width: 1100px) {
  .filter-grid { grid-template-columns: repeat(2, minmax(180px, 1fr)); }
  .field-like-range { grid-column: span 2; }
}

@media (max-width: 720px) {
  .filter-grid { grid-template-columns: 1fr; }
  .field-like-range { grid-column: span 1; }
  .modal-grid { grid-template-columns: 1fr; }
  .kw-row { grid-template-columns: 1fr; }
}
</style>
