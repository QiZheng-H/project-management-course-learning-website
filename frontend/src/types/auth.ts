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
