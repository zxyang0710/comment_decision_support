/** API 通用响应（与后端 Result 一致：code 1 成功，0 失败） */
export interface AjaxResult<T = unknown> {
  code: number
  msg: string
  data?: T
}

/** 分页列表响应（data 为 { total, rows } 时使用） */
export interface TableDataInfo<T = unknown> {
  code: number
  msg: string
  total: number
  rows: T[]
}

/** 分页查询参数 */
export interface PageDomain {
  pageNum?: number
  pageSize?: number
  orderByColumn?: string
  isAsc?: string
}
