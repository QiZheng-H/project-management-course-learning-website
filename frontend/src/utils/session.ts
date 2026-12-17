const TOKEN_KEY = 'spm.access-token'

export function getStoredToken(): string | null {
  try {
    return sessionStorage.getItem(TOKEN_KEY)
  } catch {
    return null
  }
}

export function setStoredToken(token: string): void {
  try {
    sessionStorage.setItem(TOKEN_KEY, token)
  } catch {
    // 浏览器禁用存储时，当前内存态仍可用于本次会话；刷新后需要重新登录。
  }
}

export function clearStoredToken(): void {
  try {
    sessionStorage.removeItem(TOKEN_KEY)
  } catch {
    // 忽略存储不可用，内存态由 Pinia 清理。
  }
}
