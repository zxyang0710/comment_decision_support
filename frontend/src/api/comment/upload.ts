import request from '@/utils/request'
import type { AjaxResult } from '@/types'
import type {
  CommentVO,
  CommentUploadSingleParams,
  CommentUploadFileResult
} from '@/types/api/comment'

/** 鍗曟潯鏂囨湰棰勬祴锛堜笉鍏ュ簱锛?*/
export function predictCommentSingle(content: string): Promise<AjaxResult<{
  emotionLabel: number
  productLabel: number
  serviceLabel: number
  keywords?: {
    text: string
    start: number
    end: number
    type: 'PRODUCT' | 'SERVICE' | string
  }[]
}>> {
  return request({
    url: '/comment/predict',
    method: 'post',
    data: { content }
  })
}

/** 鏂囦欢棰勬祴棰勮锛堜笉鍏ュ簱锛岃繑鍥炲甫棰勬祴鏍囩鐨?rows锛?*/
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
    timeout: 1800000 // 鏂囦欢棰勬祴鍙兘杈冩參锛岃缃?5 鍒嗛挓瓒呮椂
  })
}

/** 鍗曟潯璇勮涓婁紶锛堝甫棰勬祴缁撴灉鍏ュ簱锛?*/
export function uploadCommentSingle(
  data: CommentUploadSingleParams
): Promise<AjaxResult<void>> {
  return request({
    url: '/comment/upload/single',
    method: 'post',
    data
  })
}

/** 鎵归噺涓婁紶璇勮锛堝甫棰勬祴缁撴灉鍏ュ簱锛?*/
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

