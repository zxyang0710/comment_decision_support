export interface KeywordSpan {
  text: string
  start: number
  end: number
  type: 'PRODUCT' | 'SERVICE' | string
}

export interface CommentVO {
  id: number
  userId?: number
  content: string
  emotionLabel?: number
  productLabel?: number
  serviceLabel?: number
  likeCount?: number
  publishTime?: string
  keywords?: KeywordSpan[]
}

export interface CommentQueryParams {
  pageNum?: number
  pageSize?: number
  userId?: number
  emotionLabel?: number
  productLabel?: number
  serviceLabel?: number
  content?: string
  likeCountMin?: number
  likeCountMax?: number
  publishDateStart?: string
  publishDateEnd?: string
  sortMode?: 'value' | 'product' | 'service' | 'emotion' | 'likes' | 'time'
}

export interface CommentUploadSingleParams {
  userId: number
  content: string
  emotionLabel: number
  productLabel: number
  serviceLabel: number
  keywords?: KeywordSpan[]
  likeCount: number
  publishTime: string
}

export interface CommentUploadFileResult {
  rows: CommentVO[]
}

export interface CommentFeedbackParams {
  userId: number
  commentId: number
  emotionLabel?: number
  productLabel?: number
  serviceLabel?: number
  keywords?: KeywordSpan[]
  reason?: string
}

export interface FeedbackVO {
  id: number
  commentId: number
  userId?: number
  emotionLabel?: number
  productLabel?: number
  serviceLabel?: number
  keywords?: KeywordSpan[]
  reason?: string
  status?: string
  batchId?: string
  createTime?: string
  learnedTime?: string
  content?: string
}

export interface CommentStatsResult {
  totalCount: number
  positiveCount: number
  neutralCount: number
  negativeCount: number
  productSuggestCount: number
  serviceSuggestCount: number
  lastModelRefreshTime?: string
}

export interface RiskTopic {
  topic: string
  count: number
  ratio?: number
}

export interface TopicInsight {
  topic: string
  count: number
  ratio?: number
  examples?: string[]
}

export interface AdviceTrend {
  direction: 'up' | 'down' | 'flat' | string
  last7dNegativeRatio: number
  last30dNegativeRatio: number
  delta: number
  last7dSampleSize?: number
  last30dSampleSize?: number
}

export interface ActionCard {
  priority: 'P1' | 'P2' | 'P3' | string
  action: string
  expectedImpact: string
  ownerRole: '' | '' | '' | string
}

export interface AccountAdviceResult {
  conclusion?: string
  riskLevel?: 'high' | 'medium' | 'low' | string
  negativeRatio: number
  sampleSize?: number
  topRiskTopics: RiskTopic[]
  topicInsights?: TopicInsight[]
  trend?: AdviceTrend
  improvementSuggestions: string[]
  actionCards?: ActionCard[]
  modelName?: string
  suggestionSource?: 'local' | 'gpt' | 'llm' | 'fallback' | string
  updatedAt?: string
}

export interface ReportSummaryResult {
  overview?: Record<string, any>
  suggestions?: string[]
}
