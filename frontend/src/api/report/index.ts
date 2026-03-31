import request from '@/utils/request'
import type { AjaxResult } from '@/types'
import type { ReportSummaryResult } from '@/types/api/comment'

/** 综合分析报告（面向商家：概览 + 标签统计 + 价值分布 + 改进建议） */
export function getReportSummary(params?: {
  startTime?: string
  endTime?: string
}): Promise<AjaxResult<ReportSummaryResult>> {
  return request({
    url: '/report/summary',
    method: 'get',
    params
  })
}

/** 仅获取改进建议（若与 summary 拆开） */
export function getReportSuggestions(params?: {
  startTime?: string
  endTime?: string
}): Promise<AjaxResult<{ suggestions: string[] }>> {
  return request({
    url: '/report/suggestions',
    method: 'get',
    params
  })
}
