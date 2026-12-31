export type RoleCode = 'STUDENT' | 'TEACHER' | 'ADMIN'

export interface UserInfo {
  id: number
  username: string
  displayName: string
  roles: RoleCode[]
}

export interface LoginRequest {
  username: string
  password: string
}

export interface LoginResponse {
  token: string
  tokenType: 'Bearer'
  expiresIn: number
  user: UserInfo
}

/**
 * 学员自助注册请求：与后端 RegisterRequest 契约一致，只提交这三个字段。
 * 角色固定由后端授予 STUDENT，不在前端提交。
 */
export interface RegisterRequest {
  username: string
  password: string
  displayName: string
}
