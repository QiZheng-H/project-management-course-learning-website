import axios, { AxiosError, type AxiosRequestConfig } from 'axios'
import type { ApiResponse } from '@/types/api'
import { clearStoredToken, getStoredToken } from '@/utils/session'

export class ApiError extends Error {
  readonly code: number
  readonly status: number

  constructor(message: string, code: number, status: number) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
  }
}

const httpClient = axios.create({
  baseURL: '/api/v1',
  timeout: 10000,
})

interface AuthErrorHandlers {
  onUnauthorized?: () => void | Promise<void>
  onForbidden?: () => void | Promise<void>
}

let authErrorHandlers: AuthErrorHandlers = {}

/**
 * 由应用入口注入路由级处理，避免 request.ts 与 router/store 形成静态循环依赖。
 */
export function registerAuthErrorHandlers(handlers: AuthErrorHandlers): void {
  authErrorHandlers = handlers
}

function isLoginRequest(config?: AxiosRequestConfig): boolean {
  const url = config?.url ?? ''
  return url.replace(/\/+$/, '').endsWith('/auth/login')
}

function fallbackMessage(status: number | undefined): string {
  switch (status) {
    case 400:
      return '请求参数有误，请检查后重试'
    case 401:
      return '登录状态已失效，请重新登录'
    case 403:
      return '无权执行该操作'
    case 404:
      return '请求的资源不存在'
    case 409:
      return '当前资源状态不允许该操作'
    case 422:
      return '业务规则校验失败，请检查输入或文件'
    case 500:
      return '服务暂时不可用，请稍后重试'
    default:
      return '请求失败，请稍后重试'
  }
}

httpClient.interceptors.request.use((config) => {
  const token = getStoredToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

httpClient.interceptors.response.use(
  (response) => {
    if (response.config.responseType === 'blob' || response.config.responseType === 'arraybuffer') {
      return response
    }
    const body = response.data as Partial<ApiResponse<unknown>> | undefined
    if (!body || typeof body.code !== 'number') {
      return Promise.reject(new ApiError('服务返回格式异常', -1, response.status))
    }
    if (body.code !== 0) {
      return Promise.reject(new ApiError(body.message || '请求失败', body.code, response.status))
    }
    return response
  },
  async (error: AxiosError<Partial<ApiResponse<unknown>>>) => {
    const status = error.response?.status ?? 0
    const body = error.response?.data
    let message: string
    if (error.code === 'ECONNABORTED') {
      message = '请求超时，请检查后端服务后重试'
    } else if (!error.response) {
      message = '无法连接服务，请确认后端服务已启动后重试'
    } else {
      message = typeof body?.message === 'string' && body.message.trim()
        ? body.message
        : fallbackMessage(status)
    }
    const code = typeof body?.code === 'number' ? body.code : -status
    const apiError = new ApiError(message, code, status)

    if (status === 401 && !isLoginRequest(error.config)) {
      if (authErrorHandlers.onUnauthorized) {
        try {
          await authErrorHandlers.onUnauthorized()
        } catch {
          clearStoredToken()
        }
      }
    } else if (status === 403 && authErrorHandlers.onForbidden) {
      try {
        await authErrorHandlers.onForbidden()
      } catch {
        // 跳转失败不覆盖原始的 403 业务错误。
      }
    }
    return Promise.reject(apiError)
  },
)

export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  const response = await httpClient.request<ApiResponse<T>>(config)
  const body = response.data
  if (!body || body.code !== 0) {
    throw new ApiError(body?.message ?? '请求失败', body?.code ?? -1, response.status)
  }
  return body.data
}

/**
 * 受保护二进制下载：仍走同一 JWT 拦截器与 401/403 处理，但不按 JSON 统一响应体解码。
 */
export async function downloadBlob(config: AxiosRequestConfig): Promise<Blob> {
  const response = await httpClient.request<Blob>({
    ...config,
    responseType: 'blob',
  })
  return response.data
}

export function getErrorMessage(error: unknown, fallback = '操作失败，请稍后重试'): string {
  if (error instanceof ApiError) {
    return error.message
  }
  if (error instanceof Error && error.message) {
    return error.message
  }
  return fallback
}
