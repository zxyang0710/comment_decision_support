import request from '@/utils/request'
import type { AjaxResult, PageDomain } from '@/types'
import type {
  CommentVO,
  CommentQueryParams,
  CommentStatsResult,
  AccountAdviceResult,
  CommentFeedbackParams,
  FeedbackVO
} from '@/types/api/comment'

export function listComment(
  query: CommentQueryParams & PageDomain
): Promise<AjaxResult<{ total: number; rows: CommentVO[] }>> {
  return request({
    url: '/comment/list',
    method: 'get',
    params: query
  })
}

export function listCommentByValue(
  query: CommentQueryParams & PageDomain
): Promise<AjaxResult<{ total: number; rows: CommentVO[] }>> {
  return request({
    url: '/comment/listByValue',
    method: 'get',
    params: query
  })
}

export function batchDeleteComment(params: {
  userId: number
  ids: number[]
}): Promise<AjaxResult<string>> {
  return request({
    url: '/comment/batch',
    method: 'delete',
    params
  })
}

export function getCommentStats(params: {
  userId: number
}): Promise<AjaxResult<CommentStatsResult>> {
  return request({
    url: '/comment/stats',
    method: 'get',
    params
  })
}

export function getAccountAdvice(params: {
  userId: number
  forceRefresh?: boolean
}): Promise<AjaxResult<AccountAdviceResult>> {
  return request({
    url: '/comment/account-advice',
    method: 'get',
    params
  })
}

export function getComment(id: number): Promise<AjaxResult<CommentVO>> {
  return request({
    url: '/comment/' + id,
    method: 'get'
  })
}

export function updateComment(
  data: Partial<CommentVO> & { id: number }
): Promise<AjaxResult> {
  return request({
    url: '/comment',
    method: 'put',
    data
  })
}

export function delComment(id: number): Promise<AjaxResult> {
  return request({
    url: '/comment/' + id,
    method: 'delete'
  })
}

export function submitFeedback(
  data: CommentFeedbackParams
): Promise<AjaxResult<{
  feedbackId?: number
  pendingCount?: number
  threshold?: number
  status?: string
  learnTriggered?: boolean
  batchId?: string
}>> {
  return request({
    url: '/comment/feedback',
    method: 'post',
    params: { userId: data.userId },
    data: {
      commentId: data.commentId,
      emotionLabel: data.emotionLabel,
      productLabel: data.productLabel,
      serviceLabel: data.serviceLabel,
      keywords: data.keywords,
      reason: data.reason
    }
  })
}

export function listFeedback(params: {
  userId: number
  pageNum?: number
  pageSize?: number
  commentId?: number
}): Promise<AjaxResult<{ total: number; rows: FeedbackVO[] }>> {
  return request({
    url: '/comment/feedback/list',
    method: 'get',
    params
  })
}

export function triggerFeedbackLearn(
  userId: number,
  force?: boolean
): Promise<AjaxResult<{ status?: string; batchId?: string }>> {
  return request({
    url: '/comment/feedback/triggerLearn',
    method: 'post',
    params: { userId },
    data: force ? { force: true } : {}
  })
}
