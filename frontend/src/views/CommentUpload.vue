<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import type { CommentVO, CommentUploadSingleParams, KeywordSpan } from '@/types/api/comment'
import {
  predictCommentSingle,
  predictCommentFile,
  uploadCommentSingle,
  uploadCommentBatch
} from '@/api/comment/upload'

const router = useRouter()

const loading = ref(false)
const predictingSingle = ref(false)
const predictingFile = ref(false)
const submittingSingle = ref(false)
const submittingBatch = ref(false)

const errorMsg = ref('')
const successMsg = ref('')

const content = ref('')
const likeCount = ref<number>(0)
const publishTime = ref('')

const predictedSingle = ref<{
  emotionLabel: number
  productLabel: number
  serviceLabel: number
  keywords?: KeywordSpan[]
} | null>(null)

const fileRef = ref<File | null>(null)
const previewRows = ref<CommentVO[]>([])
const previewPageNum = ref(1)
const previewPageSize = ref(10)

// 当前激活的 tab
const activeTab = ref<'single' | 'batch'>('single')

const getUserId = () => {
  const userIdStr = localStorage.getItem('userId')
  const userId = userIdStr ? Number(userIdStr) : 0
  return userId || null
}

const canPredictSingle = computed(() => content.value.trim().length > 0)
const canSubmitSingle = computed(() => {
  return (
    !!getUserId() &&
    content.value.trim().length > 0 &&
    predictedSingle.value != null
  )
})

const clearMessages = () => {
  errorMsg.value = ''
  successMsg.value = ''
}

const backToList = () => router.push('/comments')

const onContentChange = () => { predictedSingle.value = null }

const predictSingle = async () => {
  clearMessages()
  const userId = getUserId()
  if (!userId) { errorMsg.value = '未获取到 userId，请重新登录'; router.push('/login'); return }
  if (!content.value.trim()) { errorMsg.value = 'content 不能为空'; return }
  predictingSingle.value = true
  try {
    const res = await predictCommentSingle(content.value)
    if (!res.data) throw new Error('预测返回为空')
    predictedSingle.value = res.data
    successMsg.value = '预测完成，请确认后提交'
  } catch (e: any) {
    errorMsg.value = e?.message || '预测失败'
  } finally {
    predictingSingle.value = false
  }
}

const submitSingle = async () => {
  clearMessages()
  const userId = getUserId()
  if (!userId) { errorMsg.value = '未获取到 userId，请重新登录'; router.push('/login'); return }
  if (!content.value.trim()) { errorMsg.value = 'content 不能为空'; return }
  if (!publishTime.value.trim()) { errorMsg.value = 'publish_time 不能为空（格式 yyyy-MM-dd）'; return }
  if (!predictedSingle.value) { errorMsg.value = '请先点击"预测"生成标签'; return }
  const finalPublishTime = publishTime.value.trim() || new Date().toISOString().slice(0, 10)
  const payload: CommentUploadSingleParams = {
    userId,
    content: content.value,
    emotionLabel: predictedSingle.value.emotionLabel,
    productLabel: predictedSingle.value.productLabel,
    serviceLabel: predictedSingle.value.serviceLabel,
    keywords: predictedSingle.value.keywords || [],
    likeCount: Number(likeCount.value) || 0,
    publishTime: finalPublishTime
  }
  submittingSingle.value = true
  try {
    await uploadCommentSingle(payload)
    successMsg.value = '提交成功'
    content.value = ''
    likeCount.value = 0
    publishTime.value = ''
    predictedSingle.value = null
  } catch (e: any) {
    errorMsg.value = e?.message || '提交失败'
  } finally {
    submittingSingle.value = false
  }
}

const onFileChange = (evt: Event) => {
  const input = evt.target as HTMLInputElement
  fileRef.value = input.files?.[0] ?? null
  previewRows.value = []
  previewPageNum.value = 1
  clearMessages()
}

const predictFile = async () => {
  clearMessages()
  const userId = getUserId()
  if (!userId) { errorMsg.value = '未获取到 userId，请重新登录'; router.push('/login'); return }
  if (!fileRef.value) { errorMsg.value = '请选择要预测的文件'; return }
  predictingFile.value = true
  try {
    const res = await predictCommentFile(fileRef.value, userId)
    previewRows.value = normalizePreviewRows((res.data || []) as any[])
    previewPageNum.value = 1
    successMsg.value = `预测完成，共 ${previewRows.value.length} 条，请确认后提交`
  } catch (e: any) {
    errorMsg.value = e?.message || '文件预测失败'
  } finally {
    predictingFile.value = false
  }
}

const canSubmitBatch = computed(() => !!getUserId() && previewRows.value.length > 0)

const submitBatch = async () => {
  clearMessages()
  const userId = getUserId()
  if (!userId) { errorMsg.value = '未获取到 userId，请重新登录'; router.push('/login'); return }
  if (!previewRows.value.length) { errorMsg.value = '请先点击"预测"生成预览数据'; return }
  submittingBatch.value = true
  try {
    await uploadCommentBatch(userId, previewRows.value)
    successMsg.value = `提交成功，共导入 ${previewRows.value.length} 条`
    previewRows.value = []
    previewPageNum.value = 1
    fileRef.value = null
  } catch (e: any) {
    errorMsg.value = e?.message || '批量提交失败'
  } finally {
    submittingBatch.value = false
  }
}

// 情感标签映射
const emotionMap: Record<number, { label: string; color: string }> = {
  0: { label: '正面', color: '#22c78a' },
  1: { label: '中性', color: '#f59d3a' },
  2: { label: '负面', color: '#f05a5a' },
}
const productMap: Record<number, { label: string; color: string }> = {
  0: { label: '无建议', color: '#94a3b8' },
  1: { label: '有建议', color: '#3b7ef8' },
}
const serviceMap: Record<number, { label: string; color: string }> = {
  0: { label: '无建议', color: '#94a3b8' },
  1: { label: '有建议', color: '#a066f5' },
}


type HighlightPiece = {
  text: string
  cls: '' | 'kw-product' | 'kw-service'
}

const normalizeKeywords = (keywords?: KeywordSpan[]) => {
  if (!keywords?.length) return [] as KeywordSpan[]
  return keywords
    .filter(k => k && typeof k.start === 'number' && typeof k.end === 'number' && k.end > k.start)
    .map(k => ({ ...k, type: String(k.type || '').toUpperCase() }))
    .filter(k => k.type === 'PRODUCT' || k.type === 'SERVICE')
    .sort((a, b) => a.start - b.start || b.end - a.end)
}

const normalizePreviewRows = (rows: any[]): CommentVO[] => {
  if (!Array.isArray(rows)) return []
  const toNumOrUndef = (v: any): number | undefined => {
    if (v === null || v === undefined || v === '') return undefined
    const n = Number(v)
    return Number.isNaN(n) ? undefined : n
  }
  return rows.map((r: any) => {
    const content = r?.content ?? r?.text ?? r?.commentContent ?? ''
    const emotionLabel = toNumOrUndef(r?.emotionLabel ?? r?.emotion_label ?? r?.emotion)
    const productLabel = toNumOrUndef(r?.productLabel ?? r?.product_label ?? r?.product)
    const serviceLabel = toNumOrUndef(r?.serviceLabel ?? r?.service_label ?? r?.service)
    const likeCount = toNumOrUndef(r?.likeCount ?? r?.like_count)
    const publishTime = String(r?.publishTime ?? r?.publish_time ?? '')
    const keywords = (r?.keywords || []) as KeywordSpan[]

    return {
      id: Number(r?.id ?? 0),
      userId: Number(r?.userId ?? r?.user_id ?? 0),
      content,
      emotionLabel,
      productLabel,
      serviceLabel,
      likeCount: likeCount ?? 0,
      publishTime: publishTime || '',
      keywords
    }
  })
}

const buildHighlightPieces = (raw: string, keywords?: KeywordSpan[]): HighlightPiece[] => {
  const content = raw || ''
  const spans = normalizeKeywords(keywords)
  if (!spans.length) return [{ text: content, cls: '' }]

  const pieces: HighlightPiece[] = []
  let cursor = 0
  for (const span of spans) {
    if (span.start < cursor || span.start >= content.length) continue
    const end = Math.min(span.end, content.length)
    if (cursor < span.start) {
      pieces.push({ text: content.slice(cursor, span.start), cls: '' })
    }
    pieces.push({
      text: content.slice(span.start, end),
      cls: span.type === 'PRODUCT' ? 'kw-product' : 'kw-service'
    })
    cursor = end
  }
  if (cursor < content.length) {
    pieces.push({ text: content.slice(cursor), cls: '' })
  }
  return pieces.length ? pieces : [{ text: content, cls: '' }]
}

const singlePieces = computed(() =>
  buildHighlightPieces(content.value, predictedSingle.value?.keywords)
)
const hasSingleHighlight = computed(() => singlePieces.value.some(p => p.cls !== ''))

const batchPieces = (row: CommentVO) =>
  buildHighlightPieces(row.content || '', row.keywords)


const previewTotalPages = computed(() =>
  Math.max(1, Math.ceil(previewRows.value.length / previewPageSize.value))
)

const previewPageRows = computed(() => {
  const start = (previewPageNum.value - 1) * previewPageSize.value
  return previewRows.value.slice(start, start + previewPageSize.value)
})

const goPreviewPage = (page: number) => {
  if (!Number.isFinite(page)) return
  let p = Math.floor(page)
  if (p < 1) p = 1
  if (p > previewTotalPages.value) p = previewTotalPages.value
  previewPageNum.value = p
}

</script>

<template>
  <div class="upload-page">

    <!-- 页头 -->
    <div class="page-header">
      <div class="page-header-left">
        <button class="back-btn" @click="backToList">
          <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
            <path d="M10 3L5 8L10 13" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>
          </svg>
          返回列表
        </button>
        <div class="page-title-wrap">
          <h1 class="page-title">提交评论</h1>
          <span class="page-subtitle">上传并分析评论情感</span>
        </div>
      </div>
    </div>

    <!-- 全局消息 -->
    <transition name="msg">
      <div v-if="errorMsg" class="msg-bar msg-error">
        <svg width="16" height="16" viewBox="0 0 16 16" fill="none"><circle cx="8" cy="8" r="7" stroke="#f05a5a" stroke-width="1.5"/><path d="M8 5v3.5M8 10.5v.5" stroke="#f05a5a" stroke-width="1.5" stroke-linecap="round"/></svg>
        {{ errorMsg }}
      </div>
    </transition>
    <transition name="msg">
      <div v-if="successMsg" class="msg-bar msg-success">
        <svg width="16" height="16" viewBox="0 0 16 16" fill="none"><circle cx="8" cy="8" r="7" stroke="#22c78a" stroke-width="1.5"/><path d="M5 8l2 2 4-4" stroke="#22c78a" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/></svg>
        {{ successMsg }}
      </div>
    </transition>

    <!-- Tab 切换 -->
    <div class="tabs">
      <button
        class="tab-btn"
        :class="{ active: activeTab === 'single' }"
        @click="activeTab = 'single'"
      >
        <svg width="15" height="15" viewBox="0 0 15 15" fill="none"><rect x="2" y="2" width="11" height="11" rx="2" stroke="currentColor" stroke-width="1.4"/><path d="M5 7.5h5M7.5 5v5" stroke="currentColor" stroke-width="1.4" stroke-linecap="round"/></svg>
        单条录入
      </button>
      <button
        class="tab-btn"
        :class="{ active: activeTab === 'batch' }"
        @click="activeTab = 'batch'"
      >
        <svg width="15" height="15" viewBox="0 0 15 15" fill="none"><path d="M2 4h11M2 7.5h11M2 11h7" stroke="currentColor" stroke-width="1.4" stroke-linecap="round"/></svg>
        批量导入
      </button>
    </div>

    <!-- 单条评论面板 -->
    <div v-if="activeTab === 'single'" class="panel">
      <div class="panel-body">

        <div class="field-group">
          <label class="field-label">评论内容</label>
          <textarea
            v-model="content"
            class="field-textarea"
            rows="4"
            placeholder="请输入评论内容，提交前需先点击「预测」获取标签…"
            @input="onContentChange"
          />
        </div>

        <div class="row-2">
          <div class="field-group">
            <label class="field-label">点赞数</label>
            <input v-model.number="likeCount" class="field-input" type="number" placeholder="0" />
          </div>
          <div class="field-group">
            <label class="field-label">发布时间 <span class="required">*</span></label>
            <input v-model="publishTime" class="field-input" type="date" />
          </div>
        </div>

        <!-- 操作按钮 -->
        <div class="btn-row">
          <button
            class="btn-secondary"
            :disabled="predictingSingle || !canPredictSingle"
            @click="predictSingle"
          >
            <span v-if="predictingSingle" class="spinner"></span>
            <svg v-else width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M7 1v2M7 11v2M1 7h2M11 7h2M2.93 2.93l1.41 1.41M9.66 9.66l1.41 1.41M2.93 11.07l1.41-1.41M9.66 4.34l1.41-1.41" stroke="currentColor" stroke-width="1.4" stroke-linecap="round"/></svg>
            {{ predictingSingle ? '预测中…' : '预测标签' }}
          </button>
          <button
            class="btn-primary"
            :disabled="submittingSingle || !canSubmitSingle"
            @click="submitSingle"
          >
            <span v-if="submittingSingle" class="spinner spinner-white"></span>
            <svg v-else width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M2 7l4 4 6-6" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>
            {{ submittingSingle ? '提交中…' : '确认提交' }}
          </button>
        </div>

        <!-- 预测结果展示 -->
        <transition name="slide-up">
          <div v-if="predictedSingle" class="predict-result">
            <div class="predict-result-title">
              <svg width="13" height="13" viewBox="0 0 13 13" fill="none"><circle cx="6.5" cy="6.5" r="5.5" stroke="#3b7ef8" stroke-width="1.3"/><path d="M4.5 6.5l1.5 1.5 3-3" stroke="#3b7ef8" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round"/></svg>
              预测结果
            </div>
            <div class="predict-tags">
              <div class="predict-tag">
                <span class="tag-key">情感</span>
                <span
                  class="tag-val"
                  :style="{ background: emotionMap[predictedSingle.emotionLabel]?.color + '18', color: emotionMap[predictedSingle.emotionLabel]?.color }"
                >
                  {{ emotionMap[predictedSingle.emotionLabel]?.label ?? predictedSingle.emotionLabel }}
                </span>
              </div>
              <div class="predict-tag">
                <span class="tag-key">产品建议</span>
                <span
                  class="tag-val"
                  :style="{ background: productMap[predictedSingle.productLabel]?.color + '18', color: productMap[predictedSingle.productLabel]?.color }"
                >
                  {{ productMap[predictedSingle.productLabel]?.label ?? predictedSingle.productLabel }}
                </span>
              </div>
              <div class="predict-tag">
                <span class="tag-key">服务建议</span>
                <span
                  class="tag-val"
                  :style="{ background: serviceMap[predictedSingle.serviceLabel]?.color + '18', color: serviceMap[predictedSingle.serviceLabel]?.color }"
                >
                  {{ serviceMap[predictedSingle.serviceLabel]?.label ?? predictedSingle.serviceLabel }}
                </span>
              </div>
            </div>
            <div class="keyword-preview">
              <div class="keyword-preview-title">关键词高亮预览</div>
              <div class="keyword-preview-content">
                <template v-for="(part, idx) in singlePieces" :key="`single-${idx}`">
                  <span :class="part.cls">{{ part.text }}</span>
                </template>
              </div>
              <div v-if="!hasSingleHighlight" class="keyword-empty-tip">
                未识别到关键词（可继续提交，后续可优化标注数据与模型）
              </div>
            </div>

          </div>
        </transition>

      </div>
    </div>

    <!-- 批量导入面板 -->
    <div v-if="activeTab === 'batch'" class="panel">
      <div class="panel-body">

        <div class="hint-box">
          <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><circle cx="7" cy="7" r="6" stroke="#3b7ef8" stroke-width="1.3"/><path d="M7 6v4M7 4.5v.5" stroke="#3b7ef8" stroke-width="1.3" stroke-linecap="round"/></svg>
          <span>表头需包含：<code>content</code>、<code>like_count</code>、<code>publish_time</code>（格式 yyyy-MM-dd）。label 列会被忽略，统一以模型预测为准。</span>
        </div>

        <!-- 文件拖放区 -->
        <label class="file-drop">
          <input type="file" accept=".xlsx,.xls,.csv" class="file-input" @change="onFileChange" />
          <div class="file-drop-inner">
            <svg width="32" height="32" viewBox="0 0 32 32" fill="none"><rect x="4" y="6" width="24" height="22" rx="3" stroke="#94a3b8" stroke-width="1.5"/><path d="M16 12v10M12 18l4 4 4-4" stroke="#3b7ef8" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/><path d="M10 6V5a2 2 0 012-2h8a2 2 0 012 2v1" stroke="#94a3b8" stroke-width="1.5"/></svg>
            <div class="file-drop-text">
              <span v-if="fileRef">已选择：{{ fileRef.name }}</span>
              <span v-else>点击或拖拽上传 Excel / CSV 文件</span>
            </div>
            <div class="file-drop-hint">支持 .xlsx · .xls · .csv</div>
          </div>
        </label>

        <div class="btn-row">
          <button
            class="btn-secondary"
            :disabled="predictingFile || !fileRef"
            @click="predictFile"
          >
            <span v-if="predictingFile" class="spinner"></span>
            <svg v-else width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M7 1v2M7 11v2M1 7h2M11 7h2M2.93 2.93l1.41 1.41M9.66 9.66l1.41 1.41M2.93 11.07l1.41-1.41M9.66 4.34l1.41-1.41" stroke="currentColor" stroke-width="1.4" stroke-linecap="round"/></svg>
            {{ predictingFile ? '模型处理中…' : '预测全部' }}
          </button>
          <button
            class="btn-primary"
            :disabled="submittingBatch || !canSubmitBatch"
            @click="submitBatch"
          >
            <span v-if="submittingBatch" class="spinner spinner-white"></span>
            <svg v-else width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M2 7l4 4 6-6" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>
            {{ submittingBatch ? '提交中…' : `确认导入${previewRows.length ? ' ' + previewRows.length + ' 条' : ''}` }}
          </button>
        </div>

        <!-- 进度条 -->
        <transition name="slide-up">
          <div v-if="predictingFile" class="progress-card">
            <div class="progress-track">
              <div class="progress-fill"></div>
            </div>
            <p class="progress-tip">模型正在逐行处理评论文本，请稍候（处理较慢是正常现象）…</p>
          </div>
        </transition>

        <!-- 预览表格 -->
        <transition name="slide-up">
          <div v-if="previewRows.length" class="table-wrap">
            <div class="table-header">
              <span class="table-title">预测预览</span>
              <span class="table-count">共 {{ previewRows.length }} 条</span>
            </div>
            <div class="table-scroll">
              <table class="data-table">
                <thead>
                  <tr>
                    <th>#</th>
                    <th>评论内容</th>
                    <th>情感</th>
                    <th>产品建议</th>
                    <th>服务建议</th>
                    <th>点赞数</th>
                    <th>发布时间</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(row, idx) in previewPageRows" :key="idx">
                    <td class="td-idx">{{ (previewPageNum - 1) * previewPageSize + idx + 1 }}</td>
                    <td class="td-content">
                      <template v-for="(part, pidx) in batchPieces(row)" :key="`${idx}-${pidx}`">
                        <span :class="part.cls">{{ part.text }}</span>
                      </template>
                    </td>
                    <td>
                      <span
                        class="label-tag"
                        :style="row.emotionLabel == null
                          ? { background: '#f3f4f6', color: '#94a3b8' }
                          : { background: emotionMap[row.emotionLabel]?.color + '18', color: emotionMap[row.emotionLabel]?.color }"
                      >{{ row.emotionLabel == null ? '-' : (emotionMap[row.emotionLabel]?.label ?? row.emotionLabel) }}</span>
                    </td>
                    <td>
                      <span
                        class="label-tag"
                        :style="row.productLabel == null
                          ? { background: '#f3f4f6', color: '#94a3b8' }
                          : { background: productMap[row.productLabel]?.color + '18', color: productMap[row.productLabel]?.color }"
                      >{{ row.productLabel == null ? '-' : (productMap[row.productLabel]?.label ?? row.productLabel) }}</span>
                    </td>
                    <td>
                      <span
                        class="label-tag"
                        :style="row.serviceLabel == null
                          ? { background: '#f3f4f6', color: '#94a3b8' }
                          : { background: serviceMap[row.serviceLabel]?.color + '18', color: serviceMap[row.serviceLabel]?.color }"
                      >{{ row.serviceLabel == null ? '-' : (serviceMap[row.serviceLabel]?.label ?? row.serviceLabel) }}</span>
                    </td>
                    <td>{{ row.likeCount }}</td>
                    <td>{{ row.publishTime }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="preview-pager">
              <div class="preview-pager-left">
                <span>Page {{ previewPageNum }} / {{ previewTotalPages }}</span>
                <span>Total {{ previewRows.length }}</span>
              </div>
              <div class="preview-pager-right">
                <select v-model.number="previewPageSize" class="page-size-sel" @change="goPreviewPage(1)">
                  <option :value="10">10 / page</option>
                  <option :value="20">20 / page</option>
                  <option :value="50">50 / page</option>
                </select>
                <button class="p-btn" :disabled="previewPageNum <= 1" @click="goPreviewPage(previewPageNum - 1)">Prev</button>
                <button class="p-btn" :disabled="previewPageNum >= previewTotalPages" @click="goPreviewPage(previewPageNum + 1)">Next</button>
              </div>
            </div>
          </div>
        </transition>

      </div>
    </div>

  </div>
</template>

<style scoped>
@import url('https://fonts.googleapis.com/css2?family=Syne:wght@600;700&family=DM+Sans:wght@300;400;500&display=swap');

/* ── 页面变量（与 Home.vue 对齐） ── */
.upload-page {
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
  --shadow-hover: 0 4px 12px rgba(0,0,0,0.10), 0 8px 24px rgba(0,0,0,0.07);
  --radius:       14px;

  max-width: 780px;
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
}

.page-header-left {
  display: flex;
  align-items: center;
  gap: 1rem;
}

.back-btn {
  display: flex;
  align-items: center;
  gap: 0.4rem;
  padding: 0.45rem 0.9rem;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 0.82rem;
  cursor: pointer;
  box-shadow: var(--shadow);
  transition: all 0.18s;
  white-space: nowrap;
}
.back-btn:hover {
  border-color: var(--accent-blue);
  color: var(--accent-blue);
}

.page-title-wrap { display: flex; flex-direction: column; gap: 2px; }
.page-title {
  font-family: 'Syne', sans-serif;
  font-size: 1.5rem;
  font-weight: 700;
  margin: 0;
  color: var(--text-primary);
  letter-spacing: -0.02em;
}
.page-subtitle { font-size: 0.8rem; color: var(--text-muted); }

/* ── 消息条 ── */
.msg-bar {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  padding: 0.7rem 1rem;
  border-radius: 10px;
  font-size: 0.85rem;
  margin-bottom: 1rem;
}
.msg-error  { background: #fff2f2; color: #c0392b; border: 1px solid #fecaca; }
.msg-success{ background: #f0fdf8; color: #166534; border: 1px solid #bbf7d0; }

.msg-enter-active, .msg-leave-active { transition: all 0.22s ease; }
.msg-enter-from, .msg-leave-to { opacity: 0; transform: translateY(-6px); }

/* ── Tab ── */
.tabs {
  display: flex;
  gap: 0.5rem;
  margin-bottom: 1.25rem;
  border-bottom: 2px solid var(--border);
  padding-bottom: 0;
}

.tab-btn {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  padding: 0.6rem 1.1rem;
  border: none;
  background: transparent;
  color: var(--text-muted);
  font-size: 0.88rem;
  font-family: 'DM Sans', sans-serif;
  cursor: pointer;
  border-bottom: 2px solid transparent;
  margin-bottom: -2px;
  transition: all 0.18s;
  border-radius: 4px 4px 0 0;
}
.tab-btn:hover { color: var(--text-primary); }
.tab-btn.active {
  color: var(--accent-blue);
  border-bottom-color: var(--accent-blue);
  font-weight: 500;
}

/* ── 面板 ── */
.panel {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  box-shadow: var(--shadow);
  animation: panel-in 0.22s ease;
}
@keyframes panel-in {
  from { opacity: 0; transform: translateY(8px); }
  to   { opacity: 1; transform: translateY(0); }
}

.panel-body { padding: 1.75rem; display: flex; flex-direction: column; gap: 1.25rem; }

/* ── 表单元素 ── */
.field-group { display: flex; flex-direction: column; gap: 0.45rem; }
.field-label { font-size: 0.82rem; font-weight: 500; color: var(--text-secondary); }
.required { color: var(--accent-red); margin-left: 2px; }

.field-input,
.field-textarea {
  width: 100%;
  box-sizing: border-box;
  padding: 0.65rem 0.85rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  font-size: 0.88rem;
  font-family: 'DM Sans', sans-serif;
  color: var(--text-primary);
  background: var(--bg);
  outline: none;
  transition: border-color 0.18s, box-shadow 0.18s;
  resize: vertical;
}
.field-input:focus,
.field-textarea:focus {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px rgba(59, 126, 248, 0.1);
  background: #fff;
}

.row-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1rem;
}

/* ── 按钮 ── */
.btn-row { display: flex; gap: 0.75rem; }

.btn-primary,
.btn-secondary {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  padding: 0.6rem 1.25rem;
  border-radius: 999px;
  font-size: 0.85rem;
  font-family: 'DM Sans', sans-serif;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.18s;
}
.btn-primary {
  background: var(--accent-blue);
  color: #fff;
  border: none;
  box-shadow: 0 2px 8px rgba(59,126,248,0.3);
}
.btn-primary:hover:not(:disabled) {
  background: #2b6ee8;
  box-shadow: 0 4px 12px rgba(59,126,248,0.4);
  transform: translateY(-1px);
}
.btn-secondary {
  background: var(--bg-card);
  color: var(--text-primary);
  border: 1px solid var(--border);
  box-shadow: var(--shadow);
}
.btn-secondary:hover:not(:disabled) {
  border-color: var(--accent-blue);
  color: var(--accent-blue);
}
.btn-primary:disabled,
.btn-secondary:disabled { opacity: 0.5; cursor: not-allowed; transform: none; }

/* ── Spinner ── */
.spinner {
  display: inline-block;
  width: 12px; height: 12px;
  border: 2px solid rgba(59,126,248,0.25);
  border-top-color: var(--accent-blue);
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}
.spinner-white {
  border-color: rgba(255,255,255,0.3);
  border-top-color: #fff;
}
@keyframes spin { to { transform: rotate(360deg); } }

/* ── 预测结果 ── */
.predict-result {
  background: #f8fbff;
  border: 1px solid #dbeafe;
  border-radius: 12px;
  padding: 1rem 1.2rem;
}
.predict-result-title {
  display: flex;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.8rem;
  font-weight: 600;
  color: var(--accent-blue);
  margin-bottom: 0.75rem;
}
.predict-tags { display: flex; gap: 1.5rem; flex-wrap: wrap; }
.predict-tag { display: flex; flex-direction: column; gap: 4px; }
.tag-key { font-size: 0.72rem; color: var(--text-muted); }
.tag-val {
  display: inline-block;
  padding: 0.2rem 0.65rem;
  border-radius: 999px;
  font-size: 0.78rem;
  font-weight: 600;
}
.keyword-preview {
  margin-top: 0.9rem;
  border-top: 1px dashed #dbeafe;
  padding-top: 0.75rem;
}
.keyword-preview-title {
  font-size: 0.74rem;
  color: var(--text-muted);
  margin-bottom: 0.35rem;
}
.keyword-preview-content {
  line-height: 1.65;
  color: var(--text-secondary);
  font-size: 0.86rem;
}
.keyword-empty-tip {
  margin-top: 0.35rem;
  font-size: 0.76rem;
  color: var(--text-muted);
}
.kw-product {
  background: rgba(59, 130, 246, 0.18);
  color: #1d4ed8;
  border-radius: 4px;
  padding: 0 2px;
}
.kw-service {
  background: rgba(147, 51, 234, 0.18);
  color: #7e22ce;
  border-radius: 4px;
  padding: 0 2px;
}

/* ── 提示框 ── */
.hint-box {
  display: flex;
  align-items: flex-start;
  gap: 0.6rem;
  padding: 0.75rem 1rem;
  background: #f0f7ff;
  border: 1px solid #dbeafe;
  border-radius: 10px;
  font-size: 0.8rem;
  color: #1e40af;
  line-height: 1.5;
}
.hint-box svg { flex-shrink: 0; margin-top: 1px; }
code {
  background: #dbeafe;
  padding: 0.1em 0.4em;
  border-radius: 4px;
  font-size: 0.78rem;
  font-family: 'Courier New', monospace;
}

/* ── 文件拖放 ── */
.file-drop {
  display: block;
  border: 2px dashed var(--border-hover);
  border-radius: 12px;
  cursor: pointer;
  transition: border-color 0.18s, background 0.18s;
}
.file-drop:hover { border-color: var(--accent-blue); background: #f8fbff; }
.file-input { display: none; }
.file-drop-inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.5rem;
  padding: 2rem;
}
.file-drop-text { font-size: 0.88rem; color: var(--text-secondary); font-weight: 500; }
.file-drop-hint { font-size: 0.75rem; color: var(--text-muted); }

/* ── 进度条 ── */
.progress-card {
  background: #f0f7ff;
  border: 1px solid #dbeafe;
  border-radius: 12px;
  padding: 1rem 1.2rem;
}
.progress-track {
  height: 6px;
  background: #dbeafe;
  border-radius: 3px;
  overflow: hidden;
}
.progress-fill {
  height: 100%;
  background: var(--accent-blue);
  border-radius: 3px;
  animation: progress-sweep 1.8s ease-in-out infinite;
}
@keyframes progress-sweep {
  0%   { width: 0%;  margin-left: 0%; }
  50%  { width: 55%; margin-left: 22%; }
  100% { width: 0%;  margin-left: 100%; }
}
.progress-tip { margin: 0.6rem 0 0; font-size: 0.78rem; color: #1e40af; text-align: center; }

/* ── 预览表格 ── */
.table-wrap {
  border: 1px solid var(--border);
  border-radius: 12px;
  overflow: hidden;
}
.table-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.75rem 1rem;
  background: #f8fafc;
  border-bottom: 1px solid var(--border);
}
.table-title { font-size: 0.85rem; font-weight: 600; color: var(--text-primary); }
.table-count {
  font-size: 0.75rem;
  padding: 0.2rem 0.65rem;
  background: #dbeafe;
  color: var(--accent-blue);
  border-radius: 999px;
  font-weight: 500;
}
.table-scroll { overflow-x: auto; }

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.82rem;
}
.data-table th {
  padding: 0.65rem 0.85rem;
  text-align: left;
  font-weight: 600;
  font-size: 0.75rem;
  color: var(--text-muted);
  letter-spacing: 0.04em;
  text-transform: uppercase;
  border-bottom: 1px solid var(--border);
  background: #fafbfd;
  white-space: nowrap;
}
.data-table td {
  padding: 0.7rem 0.85rem;
  border-bottom: 1px solid #f1f4f9;
  color: var(--text-primary);
  vertical-align: middle;
}
.data-table tbody tr:last-child td { border-bottom: none; }
.data-table tbody tr:hover td { background: #f8fbff; }

.td-idx { color: var(--text-muted); font-size: 0.75rem; width: 36px; }
.td-content { max-width: 320px; }

.label-tag {
  display: inline-block;
  padding: 0.18rem 0.6rem;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 600;
  white-space: nowrap;
}

/* ── slide-up 动画 ── */
.slide-up-enter-active, .slide-up-leave-active { transition: all 0.22s ease; }
.slide-up-enter-from, .slide-up-leave-to { opacity: 0; transform: translateY(8px); }


.preview-pager {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 0.6rem;
  padding: 0.7rem 0.9rem;
  border-top: 1px solid var(--border);
  background: #fbfcff;
  flex-wrap: wrap;
}
.preview-pager-left {
  display: flex;
  gap: 0.7rem;
  font-size: 0.76rem;
  color: var(--text-muted);
}
.preview-pager-right {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}
.page-size-sel {
  padding: 0.28rem 0.5rem;
  border: 1px solid var(--border);
  border-radius: 7px;
  font-size: 0.78rem;
  color: var(--text-secondary);
  background: #fff;
}
.p-btn {
  border: 1px solid var(--border);
  background: #fff;
  color: var(--text-secondary);
  border-radius: 7px;
  font-size: 0.78rem;
  padding: 0.26rem 0.62rem;
  cursor: pointer;
}
.p-btn:hover:not(:disabled) {
  border-color: var(--accent-blue);
  color: var(--accent-blue);
}
.p-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

</style>
