import type { LoginRequest, LoginResponse, RegisterRequest, UserInfo } from '@/types/auth'
import { request } from '@/utils/request'

export function loginApi(payload: LoginRequest): Promise<LoginResponse> {
  return request<LoginResponse>({
    url: '/auth/login',
    method: 'POST',
    data: payload,
  })
}

export function getCurrentUserApi(): Promise<UserInfo> {
  return request<UserInfo>({
    url: '/auth/me',
    method: 'GET',
  })
}

/**
 * 学员自助注册（公开接口）。成功返回后端规范化后的用户信息，不返回令牌，不会自动登录。
 * 用户名重复时后端返回 409 / 40901，错误信息由 request.ts 统一转换为可读的 ApiError。
 */
export function registerApi(payload: RegisterRequest): Promise<UserInfo> {
  return request<UserInfo>({
    url: '/auth/register',
    method: 'POST',
    data: payload,
  })
}
