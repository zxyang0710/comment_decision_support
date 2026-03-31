import request from '@/utils/request'
import type { AjaxResult } from '@/types'

/** 用户信息模型 */
export interface UserVO {
  id: number
  username: string
  avatar?: string
  gender: number // 0未知 1男 2女
  registerTime: string
}

/** 修改资料参数 */
export interface UpdateProfileParams {
  userId: number
  username?: string
  avatar?: string
  gender?: number
}

/** 修改密码参数 */
export interface UpdatePasswordParams {
  userId: number
  oldPassword: string
  newPassword: string
}

/** 获取个人资料 */
export function getUserProfile(userId: number): Promise<AjaxResult<UserVO>> {
  return request({
    url: '/user/profile',
    method: 'get',
    params: { userId }
  })
}

/** 更新个人资料 */
export function updateUserProfile(data: UpdateProfileParams): Promise<AjaxResult<string>> {
  return request({
    url: '/user/profile',
    method: 'put',
    data
  })
}

/** 修改密码 */
export function updateUserPassword(data: UpdatePasswordParams): Promise<AjaxResult<string>> {
  return request({
    url: '/user/password',
    method: 'post',
    data
  })
}
