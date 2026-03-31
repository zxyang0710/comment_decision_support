import request from '@/utils/request'
import type { AjaxResult, PageDomain } from '@/types'
import type {
  CommentVO,
  CommentQueryParams,
  CommentFeedbackParams,
  FeedbackVO
} from '@/types/api/comment'

/** 评论分页列表（默认排序），返回 data: { total, rows } */
export function listComment(
  query: CommentQueryParams & PageDomain
): Promise<AjaxResult<{ total: number; rows: CommentVO[] }>> {
  return request({
    url: '/comment/list',
    method: 'get',
    params: query
  })
}

/** 评论分页列表（按价值计算后排序），返回 data: { total, rows } */
export function listCommentByValue(
  query: CommentQueryParams & PageDomain
): Promise<AjaxResult<{ total: number; rows: CommentVO[] }>> {
  return request({
    url: '/comment/listByValue',
    method: 'get',
    params: query
  })
}

/** 批量删除评论（仅删除当前 userId 的评论） */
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

/** 评论详情（含关键词、关键句） */
export function getComment(id: number): Promise<AjaxResult<CommentVO>> {
  return request({
    url: '/comment/' + id,
    method: 'get'
  })
}

/** 修改评论 */
export function updateComment(
  data: Partial<CommentVO> & { id: number }
): Promise<AjaxResult> {
  return request({
    url: '/comment',
    method: 'put',
    data
  })
}

/** 删除评论 */
export function delComment(id: number): Promise<AjaxResult> {
  return request({
    url: '/comment/' + id,
    method: 'delete'
  })
}

/** 提交反馈（用户纠正标签） */
export function submitFeedback(
  data: CommentFeedbackParams
): Promise<AjaxResult<{ feedbackId?: number; pendingCount?: number }>> {
  return request({
    url: '/comment/feedback',
    method: 'post',
    data
  })
}

/** 反馈列表（可选） */
export function listFeedback(params: {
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

/** 触发反馈学习（每100条一次，可选接口） */
export function triggerFeedbackLearn(
  force?: boolean
): Promise<AjaxResult<{ status?: string; batchId?: string }>> {
  return request({
    url: '/comment/feedback/triggerLearn',
    method: 'post',
    data: force ? { force: true } : {}
  })
}
