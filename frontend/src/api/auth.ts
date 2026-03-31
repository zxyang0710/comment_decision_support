import request from '@/utils/request'
import type { AjaxResult } from '@/types'

export interface LoginParams {
  username: string
  password: string
}

export interface LoginResult {
  token: string
  username: string
  userId: number
}

/**
 * 登录接口
 * 后端地址：POST /login
 */
export function login(data: LoginParams): Promise<AjaxResult<LoginResult>> {
  return request({
    url: '/login',
    method: 'post',
    data
  })
}

