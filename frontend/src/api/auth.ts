import request from '@/utils/request'
import type { AjaxResult } from '@/types'

export interface AuthParams {
  username: string
  password: string
}

export interface AuthResult {
  token: string
  username: string
  userId: number
}

/**
 * Login endpoint.
 */
export function login(data: AuthParams): Promise<AjaxResult<AuthResult>> {
  return request({
    url: '/login',
    method: 'post',
    data
  })
}

/**
 * Register endpoint.
 */
export function register(data: AuthParams): Promise<AjaxResult<AuthResult>> {
  return request({
    url: '/register',
    method: 'post',
    data
  })
}
