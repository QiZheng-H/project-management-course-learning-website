import type { LoginRequest, LoginResponse, UserInfo } from '@/types/auth'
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
