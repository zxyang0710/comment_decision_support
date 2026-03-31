import request from '@/utils/request'
import type { AjaxResult } from '@/types'
import type {
  CommentVO,
  CommentUploadSingleParams,
  CommentUploadFileResult
} from '@/types/api/comment'

/** 单条文本预测（不入库） */
export function predictCommentSingle(content: string): Promise<AjaxResult<{
  emotionLabel: number
  productLabel: number
  serviceLabel: number
}>> {
  return request({
    url: '/comment/predict',
    method: 'post',
    data: { content }
  })
}

/** 文件预测预览（不入库，返回带预测标签的 rows） */
export function predictCommentFile(
  file: File,
  userId: number
): Promise<AjaxResult<CommentVO[]>> {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('userId', String(userId))
  return request({
    url: '/comment/predict/file',
    method: 'post',
    data: formData,
    timeout: 300000 // 文件预测可能较慢，设置 5 分钟超时
  })
}

/** 单条评论上传（带预测结果入库） */
export function uploadCommentSingle(
  data: CommentUploadSingleParams
): Promise<AjaxResult<void>> {
  return request({
    url: '/comment/upload/single',
    method: 'post',
    data
  })
}

/** 批量上传评论（带预测结果入库） */
export function uploadCommentBatch(
  userId: number,
  rows: CommentVO[]
): Promise<AjaxResult<void>> {
  return request({
    url: '/comment/upload/batch',
    method: 'post',
    data: { userId, rows }
  })
}
