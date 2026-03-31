<script setup lang="ts">
import { onMounted, ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { listComment, listCommentByValue, batchDeleteComment } from '@/api/comment'
import type { CommentVO, CommentQueryParams } from '@/types/api/comment'

const router = useRouter()

const loading = ref(false)
const errorMsg = ref('')
const comments = ref<CommentVO[]>([])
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

const totalPages = computed(() => Math.ceil(total.value / query.value.pageSize) || 1)

const selectedIds = ref<number[]>([])
const isAllSelected = computed(() =>
  comments.value.length > 0 && selectedIds.value.length === comments.value.length
)
const toggleSelectAll = () => {
  isAllSelected.value ? selectedIds.value = [] : selectedIds.value = comments.value.map(c => c.id)
}

const getUserId = () => { const s = localStorage.getItem('userId'); return s ? Number(s) : null }

const emotionMap: Record<number, { label: string; cls: string }> = {
  0: { label: '正向', cls: 'tag-pos' },
  1: { label: '中性', cls: 'tag-neu' },
  2: { label: '负向', cls: 'tag-neg' },
}

const loadData = async () => {
  const userId = getUserId()
  if (!userId) { router.push('/login'); return }
  query.value.userId = userId
  loading.value = true
  errorMsg.value = ''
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
        } catch { /* ignore */ }
      }
      res = await listCommentByValue({ ...query.value, ...weightParams } as any)
    } else {
      res = await listComment(query.value)
    }
    if (res.data) { total.value = res.data.total; comments.value = res.data.rows }
  } catch (e: any) {
    errorMsg.value = e?.message || '加载失败'
  } finally {
    loading.value = false
  }
}

const normalizeRanges = () => {
  const min = query.value.likeCountMin, max = query.value.likeCountMax
  if (min != null && max != null && min !== (undefined as any) && max !== (undefined as any)) {
    if (Number(min) > Number(max)) { query.value.likeCountMin = Number(max) as any; query.value.likeCountMax = Number(min) as any }
  }
}

const onJump = () => {
  const v = Number(jumpPage.value)
  if (!v || Number.isNaN(v)) return
  let t = Math.floor(v)
  if (t < 1) t = 1
  if (t > totalPages.value) t = totalPages.value
  query.value.pageNum = t; jumpPage.value = ''; loadData()
}

const handleSearch = () => { normalizeRanges(); query.value.pageNum = 1; loadData() }

const resetQuery = () => {
  query.value = {
    pageNum: 1, pageSize: query.value.pageSize, userId: getUserId() || 0,
    emotionLabel: undefined as any, productLabel: undefined as any, serviceLabel: undefined as any,
    content: '', likeCountMin: undefined as any, likeCountMax: undefined as any,
    publishDateStart: '', publishDateEnd: '', sortMode: 'value'
  }
  loadData()
}

const deleteSuccess = ref('')
const handleBatchDelete = async () => {
  if (!selectedIds.value.length) return
  if (!confirm(`确定要删除选中的 ${selectedIds.value.length} 条评论吗？此操作不可撤销。`)) return
  const userId = getUserId(); if (!userId) return
  try {
    await batchDeleteComment({ userId, ids: selectedIds.value })
    deleteSuccess.value = `已删除 ${selectedIds.value.length} 条评论`
    setTimeout(() => deleteSuccess.value = '', 3000)
    if (comments.value.length === selectedIds.value.length && query.value.pageNum > 1) query.value.pageNum--
    loadData()
  } catch (e: any) { errorMsg.value = e?.message || '删除失败' }
}

const setSortMode = (mode: any) => { query.value.sortMode = mode; handleSearch() }

const sortModes = [
  { key: 'value',   label: '价值优先' },
  { key: 'emotion', label: '负向优先' },
  { key: 'product', label: '商品建议' },
  { key: 'service', label: '服务建议' },
  { key: 'likes',   label: '点赞量' },
  { key: 'time',    label: '最新发布' },
]

onMounted(() => loadData())
</script>

<template>
  <div class="page">

    <!-- 页头 -->
    <div class="page-header">
      <div>
        <h1 class="page-title">评论管理</h1>
        <p class="page-sub">共 <strong>{{ total }}</strong> 条记录</p>
      </div>
      <div class="header-actions">
        <transition name="msg">
          <div v-if="deleteSuccess" class="msg-bar msg-success">
            <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><circle cx="7" cy="7" r="6" stroke="#22c78a" stroke-width="1.3"/><path d="M4.5 7l2 2 3-3" stroke="#22c78a" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round"/></svg>
            {{ deleteSuccess }}
          </div>
        </transition>
        <button
          class="btn-del"
          :class="{ 'btn-del-active': selectedIds.length > 0 }"
          :disabled="selectedIds.length === 0"
          @click="handleBatchDelete"
        >
          <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M2 4h10M5 4V3a1 1 0 011-1h2a1 1 0 011 1v1M6 7v3M8 7v3M3 4l1 7a1 1 0 001 1h4a1 1 0 001-1l1-7" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/></svg>
          删除{{ selectedIds.length > 0 ? ` (${selectedIds.length})` : '' }}
        </button>
        <button class="btn-primary" @click="router.push('/comment/upload')">
          <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M7 2v10M2 7h10" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>
          提交评论
        </button>
      </div>
    </div>

    <!-- 筛选面板 -->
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
          <div class="input-wrap">
            <svg class="input-icon" width="13" height="13" viewBox="0 0 13 13" fill="none"><circle cx="5.5" cy="5.5" r="4.5" stroke="#a0aabf" stroke-width="1.3"/><path d="M9 9l2.5 2.5" stroke="#a0aabf" stroke-width="1.3" stroke-linecap="round"/></svg>
            <input v-model="query.content" class="field-input with-icon" type="text" placeholder="搜索评论内容…" @keydown.enter="handleSearch" />
          </div>
        </div>
        <div class="field-group">
          <label class="field-label">点赞区间</label>
          <div class="range-row">
            <input v-model.number="query.likeCountMin" class="field-input" type="number" placeholder="最小" @keydown.enter="handleSearch" />
            <span class="range-sep">—</span>
            <input v-model.number="query.likeCountMax" class="field-input" type="number" placeholder="最大" @keydown.enter="handleSearch" />
          </div>
        </div>
        <div class="field-group">
          <label class="field-label">发布日期</label>
          <div class="range-row">
            <input v-model="query.publishDateStart" class="field-input" type="date" />
            <span class="range-sep">—</span>
            <input v-model="query.publishDateEnd" class="field-input" type="date" />
          </div>
        </div>
      </div>

      <div class="filter-footer">
        <!-- 排序 tabs -->
        <div class="sort-tabs">
          <button
            v-for="s in sortModes" :key="s.key"
            class="sort-tab"
            :class="{ active: query.sortMode === s.key }"
            @click="setSortMode(s.key)"
          >{{ s.label }}</button>
        </div>
        <div class="filter-btns">
          <button class="btn-ghost" @click="resetQuery">重置</button>
          <button class="btn-primary" @click="handleSearch">
            <svg width="13" height="13" viewBox="0 0 13 13" fill="none"><circle cx="5.5" cy="5.5" r="4.5" stroke="currentColor" stroke-width="1.4"/><path d="M9 9l2.5 2.5" stroke="currentColor" stroke-width="1.4" stroke-linecap="round"/></svg>
            筛选
          </button>
        </div>
      </div>
    </div>

    <!-- 错误提示 -->
    <transition name="msg">
      <div v-if="errorMsg" class="msg-bar msg-error">
        <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><circle cx="7" cy="7" r="6" stroke="#f05a5a" stroke-width="1.3"/><path d="M7 4.5v3M7 9v.5" stroke="#f05a5a" stroke-width="1.3" stroke-linecap="round"/></svg>
        {{ errorMsg }}
      </div>
    </transition>

    <!-- 表格 -->
    <div class="table-card">

      <!-- Loading -->
      <div v-if="loading" class="loading-overlay">
        <div class="loading-inner">
          <div class="spin-ring"></div>
          <span>加载中…</span>
        </div>
      </div>

      <div class="table-scroll">
        <table class="data-table">
          <thead>
            <tr>
              <th class="th-check">
                <label class="checkbox-wrap">
                  <input type="checkbox" :checked="isAllSelected" @change="toggleSelectAll" />
                  <span class="checkmark"></span>
                </label>
              </th>
              <th>评论内容</th>
              <th class="th-center">情感倾向</th>
              <th class="th-center">商品建议</th>
              <th class="th-center">服务建议</th>
              <th class="th-center">点赞</th>
              <th class="th-center">发布时间</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="item in comments"
              :key="item.id"
              :class="{ 'row-selected': selectedIds.includes(item.id) }"
            >
              <td class="td-check">
                <label class="checkbox-wrap">
                  <input type="checkbox" v-model="selectedIds" :value="item.id" />
                  <span class="checkmark"></span>
                </label>
              </td>
              <td class="td-content">{{ item.content }}</td>
              <td class="td-center">
                <span class="tag" :class="emotionMap[item.emotionLabel]?.cls">
                  {{ emotionMap[item.emotionLabel]?.label ?? item.emotionLabel }}
                </span>
              </td>
              <td class="td-center">
                <span class="tag" :class="item.productLabel === 1 ? 'tag-yes' : 'tag-no'">
                  {{ item.productLabel === 1 ? '有建议' : '无建议' }}
                </span>
              </td>
              <td class="td-center">
                <span class="tag" :class="item.serviceLabel === 1 ? 'tag-yes' : 'tag-no'">
                  {{ item.serviceLabel === 1 ? '有建议' : '无建议' }}
                </span>
              </td>
              <td class="td-center td-like">
                <svg width="12" height="12" viewBox="0 0 12 12" fill="none"><path d="M2 6c0-1.1.9-2 2-2 .7 0 1.4.4 1.8 1 .4-.6 1-.9 1.7-1C8.7 4 10 5 10 6.5c0 2-4 4-4 4S2 8.5 2 6z" fill="#f05a5a" opacity=".8"/></svg>
                {{ item.likeCount ?? 0 }}
              </td>
              <td class="td-center td-time">{{ item.publishTime ?? '—' }}</td>
            </tr>

            <!-- 空状态 -->
            <tr v-if="!loading && comments.length === 0">
              <td colspan="7" class="td-empty">
                <div class="empty-state">
                  <svg width="40" height="40" viewBox="0 0 40 40" fill="none"><rect x="6" y="8" width="28" height="26" rx="3" stroke="#d1d5db" stroke-width="1.5"/><path d="M13 16h14M13 21h10M13 26h7" stroke="#d1d5db" stroke-width="1.5" stroke-linecap="round"/></svg>
                  <p>没有找到符合条件的评论</p>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- 分页 -->
      <div class="pager">
        <div class="pager-left">
          <select v-model="query.pageSize" class="page-size-sel" @change="handleSearch">
            <option :value="10">10 条/页</option>
            <option :value="20">20 条/页</option>
            <option :value="50">50 条/页</option>
          </select>
          <span class="pager-total">共 {{ total }} 条</span>
        </div>

        <div class="pager-right">
          <button class="p-btn" :disabled="query.pageNum <= 1" @click="query.pageNum--; loadData()">
            <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M9 3L5 7l4 4" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/></svg>
          </button>

          <!-- 页码按钮 -->
          <div class="page-nums">
            <template v-for="p in totalPages" :key="p">
              <button
                v-if="p === 1 || p === totalPages || Math.abs(p - query.pageNum) <= 1"
                class="p-num"
                :class="{ active: p === query.pageNum }"
                @click="query.pageNum = p; loadData()"
              >{{ p }}</button>
              <span
                v-else-if="p === 2 && query.pageNum > 3"
                class="p-ellipsis"
              >…</span>
              <span
                v-else-if="p === totalPages - 1 && query.pageNum < totalPages - 2"
                class="p-ellipsis"
              >…</span>
            </template>
          </div>

          <button class="p-btn" :disabled="query.pageNum >= totalPages" @click="query.pageNum++; loadData()">
            <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M5 3l4 4-4 4" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/></svg>
          </button>

          <div class="jump-wrap">
            <span class="jump-label">跳至</span>
            <input v-model="jumpPage" class="jump-input" type="number" min="1" :max="totalPages" @keydown.enter="onJump" />
            <span class="jump-label">页</span>
            <button class="p-btn" :disabled="!jumpPage" @click="onJump">GO</button>
          </div>
        </div>
      </div>

    </div>
  </div>
</template>

<style scoped>
@import url('https://fonts.googleapis.com/css2?family=Syne:wght@600;700&family=DM+Sans:wght@300;400;500&display=swap');

.page {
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
  --shadow:       0 1px 4px rgba(0,0,0,0.06), 0 4px 16px rgba(0,0,0,0.05);
  --radius:       14px;

  display: flex;
  flex-direction: column;
  gap: 1.1rem;
  font-family: 'DM Sans', sans-serif;
  color: var(--text-primary);
}

/* ── 页头 ── */
.page-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 1rem;
}
.page-title {
  font-family: 'Syne', sans-serif;
  font-size: 1.5rem;
  font-weight: 700;
  margin: 0 0 2px;
  letter-spacing: -0.02em;
}
.page-sub { font-size: 0.8rem; color: var(--text-muted); margin: 0; }
.page-sub strong { color: var(--accent-blue); }

.header-actions {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  flex-wrap: wrap;
}

.btn-primary {
  display: flex; align-items: center; gap: 0.4rem;
  padding: 0.55rem 1.1rem;
  background: var(--accent-blue);
  color: #fff;
  border: none;
  border-radius: 10px;
  font-size: 0.85rem;
  font-family: 'DM Sans', sans-serif;
  font-weight: 500;
  cursor: pointer;
  box-shadow: 0 2px 8px rgba(59,126,248,0.25);
  transition: all 0.18s;
}
.btn-primary:hover { background: #2b6ee8; transform: translateY(-1px); }

.btn-ghost {
  display: flex; align-items: center; gap: 0.4rem;
  padding: 0.55rem 1rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 0.85rem;
  font-family: 'DM Sans', sans-serif;
  cursor: pointer;
  box-shadow: var(--shadow);
  transition: all 0.18s;
}
.btn-ghost:hover { border-color: var(--accent-blue); color: var(--accent-blue); }

.btn-del {
  display: flex; align-items: center; gap: 0.4rem;
  padding: 0.55rem 1rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-card);
  color: var(--text-muted);
  font-size: 0.85rem;
  font-family: 'DM Sans', sans-serif;
  cursor: pointer;
  transition: all 0.18s;
  opacity: 0.6;
}
.btn-del-active {
  border-color: #fecaca;
  background: #fff5f5;
  color: var(--accent-red);
  opacity: 1;
}
.btn-del:disabled { cursor: not-allowed; }

/* ── 消息 ── */
.msg-bar {
  display: flex; align-items: center; gap: 0.5rem;
  padding: 0.5rem 0.85rem;
  border-radius: 8px;
  font-size: 0.8rem;
}
.msg-error  { background: #fff2f2; color: #c0392b; border: 1px solid #fecaca; }
.msg-success{ background: #f0fdf8; color: #166534; border: 1px solid #bbf7d0; }
.msg-enter-active, .msg-leave-active { transition: all 0.2s ease; }
.msg-enter-from, .msg-leave-to { opacity: 0; transform: translateY(-4px); }

/* ── 筛选卡 ── */
.filter-card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 1.4rem 1.5rem 1.1rem;
  box-shadow: var(--shadow);
}

.filter-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 1rem;
  margin-bottom: 1.1rem;
}

.field-group { display: flex; flex-direction: column; gap: 0.4rem; }
.field-label { font-size: 0.75rem; font-weight: 600; color: var(--text-secondary); letter-spacing: 0.03em; text-transform: uppercase; }

.field-select,
.field-input {
  padding: 0.55rem 0.8rem;
  border: 1px solid var(--border);
  border-radius: 9px;
  font-size: 0.85rem;
  font-family: 'DM Sans', sans-serif;
  color: var(--text-primary);
  background: #fafbfd;
  outline: none;
  transition: border-color 0.18s, box-shadow 0.18s;
  width: 100%;
  box-sizing: border-box;
}
.field-select:focus,
.field-input:focus {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px rgba(59,126,248,0.1);
  background: #fff;
}

.input-wrap { position: relative; }
.input-icon { position: absolute; left: 0.7rem; top: 50%; transform: translateY(-50%); pointer-events: none; }
.with-icon { padding-left: 2rem; }

.range-row {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}
.range-row .field-input { flex: 1; min-width: 0; }
.range-sep { color: var(--text-muted); font-size: 0.85rem; flex-shrink: 0; }

.filter-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 1rem;
  border-top: 1px solid var(--border);
  flex-wrap: wrap;
  gap: 0.75rem;
}

.sort-tabs { display: flex; gap: 0.4rem; flex-wrap: wrap; }
.sort-tab {
  padding: 0.35rem 0.85rem;
  border: 1px solid var(--border);
  border-radius: 999px;
  font-size: 0.8rem;
  font-family: 'DM Sans', sans-serif;
  cursor: pointer;
  color: var(--text-secondary);
  background: transparent;
  transition: all 0.18s;
}
.sort-tab:hover { border-color: var(--accent-blue); color: var(--accent-blue); }
.sort-tab.active {
  background: #eef4ff;
  border-color: var(--accent-blue);
  color: var(--accent-blue);
  font-weight: 500;
}

.filter-btns { display: flex; gap: 0.5rem; }

/* ── 表格卡 ── */
.table-card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  box-shadow: var(--shadow);
  overflow: hidden;
  position: relative;
}

/* Loading overlay */
.loading-overlay {
  position: absolute; inset: 0;
  background: rgba(255,255,255,0.8);
  display: flex; align-items: center; justify-content: center;
  z-index: 10;
  border-radius: var(--radius);
}
.loading-inner {
  display: flex; flex-direction: column; align-items: center; gap: 0.75rem;
  font-size: 0.85rem; color: var(--text-muted);
}
.spin-ring {
  width: 28px; height: 28px;
  border: 2.5px solid #e4e8f0;
  border-top-color: var(--accent-blue);
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}
@keyframes spin { to { transform: rotate(360deg); } }

.table-scroll { overflow-x: auto; }

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.85rem;
}

.data-table thead th {
  padding: 0.75rem 1rem;
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--text-muted);
  letter-spacing: 0.06em;
  text-transform: uppercase;
  background: #fafbfd;
  border-bottom: 1px solid var(--border);
  white-space: nowrap;
}
.th-check { width: 44px; }
.th-center { text-align: center; }

.data-table tbody td {
  padding: 0.85rem 1rem;
  border-bottom: 1px solid #f1f4f9;
  color: var(--text-primary);
  vertical-align: middle;
}
.data-table tbody tr:last-child td { border-bottom: none; }
.data-table tbody tr:hover td { background: #f8fbff; }
.data-table tbody tr.row-selected td { background: #eef4ff; }

.td-check { width: 44px; }
.td-content { max-width: 380px; line-height: 1.55; color: var(--text-secondary); }
.td-center { text-align: center; }
.td-like {
  display: flex; align-items: center; justify-content: center; gap: 0.3rem;
  font-weight: 500; color: var(--text-secondary);
}
.td-time { font-size: 0.78rem; color: var(--text-muted); white-space: nowrap; }

/* 自定义 checkbox */
.checkbox-wrap {
  display: inline-flex; align-items: center; cursor: pointer;
  position: relative; width: 16px; height: 16px;
}
.checkbox-wrap input { opacity: 0; position: absolute; width: 0; height: 0; }
.checkmark {
  width: 16px; height: 16px;
  border: 1.5px solid var(--border-hover);
  border-radius: 4px;
  background: #fafbfd;
  transition: all 0.15s;
  display: flex; align-items: center; justify-content: center;
  flex-shrink: 0;
}
.checkbox-wrap input:checked + .checkmark {
  background: var(--accent-blue);
  border-color: var(--accent-blue);
}
.checkbox-wrap input:checked + .checkmark::after {
  content: '';
  display: block;
  width: 4px; height: 7px;
  border: 1.5px solid #fff;
  border-top: none; border-left: none;
  transform: rotate(45deg) translate(-1px, -1px);
}

/* ── 标签 ── */
.tag {
  display: inline-block;
  padding: 0.2rem 0.65rem;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 600;
  white-space: nowrap;
}
.tag-pos { background: #ecfdf7; color: #059669; }
.tag-neu { background: #fef9ec; color: #d97706; }
.tag-neg { background: #fff1f1; color: #dc2626; }
.tag-yes { background: #eef4ff; color: var(--accent-blue); }
.tag-no  { background: #f3f4f6; color: #94a3b8; }

/* ── 空状态 ── */
.td-empty { padding: 3.5rem 0; }
.empty-state {
  display: flex; flex-direction: column; align-items: center; gap: 0.75rem;
  color: var(--text-muted); font-size: 0.85rem;
}
.empty-state p { margin: 0; }

/* ── 分页 ── */
.pager {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 0.85rem 1.25rem;
  background: #fafbfd;
  border-top: 1px solid var(--border);
  flex-wrap: wrap;
  gap: 0.75rem;
}
.pager-left { display: flex; align-items: center; gap: 0.75rem; }
.pager-total { font-size: 0.8rem; color: var(--text-muted); }
.page-size-sel {
  padding: 0.35rem 0.6rem;
  border: 1px solid var(--border);
  border-radius: 7px;
  font-size: 0.8rem;
  font-family: 'DM Sans', sans-serif;
  color: var(--text-secondary);
  background: var(--bg-card);
  outline: none;
  cursor: pointer;
}

.pager-right { display: flex; align-items: center; gap: 0.4rem; flex-wrap: wrap; }

.p-btn {
  display: flex; align-items: center; justify-content: center;
  min-width: 32px; height: 32px;
  padding: 0 0.5rem;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 0.78rem;
  font-family: 'DM Sans', sans-serif;
  cursor: pointer;
  transition: all 0.15s;
}
.p-btn:hover:not(:disabled) { border-color: var(--accent-blue); color: var(--accent-blue); }
.p-btn:disabled { opacity: 0.4; cursor: not-allowed; }

.page-nums { display: flex; gap: 0.3rem; align-items: center; }
.p-num {
  min-width: 32px; height: 32px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 0.8rem;
  font-family: 'DM Sans', sans-serif;
  cursor: pointer;
  transition: all 0.15s;
}
.p-num:hover { border-color: var(--accent-blue); color: var(--accent-blue); }
.p-num.active {
  background: var(--accent-blue);
  border-color: var(--accent-blue);
  color: #fff;
  font-weight: 600;
}
.p-ellipsis { color: var(--text-muted); font-size: 0.85rem; padding: 0 2px; }

.jump-wrap {
  display: flex; align-items: center; gap: 0.35rem;
  margin-left: 0.25rem;
}
.jump-label { font-size: 0.78rem; color: var(--text-muted); }
.jump-input {
  width: 52px;
  padding: 0.3rem 0.45rem;
  border: 1px solid var(--border);
  border-radius: 7px;
  font-size: 0.8rem;
  font-family: 'DM Sans', sans-serif;
  text-align: center;
  outline: none;
  transition: border-color 0.18s;
}
.jump-input:focus { border-color: var(--accent-blue); }
</style>