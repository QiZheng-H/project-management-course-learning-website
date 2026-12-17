import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getCurrentUserApi, loginApi } from '@/api/auth'
import type { LoginRequest, LoginResponse, RoleCode, UserInfo } from '@/types/auth'
import { ApiError } from '@/utils/request'
import { clearStoredToken, getStoredToken, setStoredToken } from '@/utils/session'

const ROLE_HOME: Record<RoleCode, string> = {
  STUDENT: '/student',
  TEACHER: '/teacher',
  ADMIN: '/admin',
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string | null>(getStoredToken())
  const user = ref<UserInfo | null>(null)
  const initialized = ref(false)
  const loadingProfile = ref(false)

  const isAuthenticated = computed(() => Boolean(token.value))
  const roles = computed<RoleCode[]>(() => user.value?.roles ?? [])
  const homePath = computed(() => {
    const firstKnownRole = roles.value.find((role) => role in ROLE_HOME)
    return firstKnownRole ? ROLE_HOME[firstKnownRole] : '/403'
  })

  function clearAuth(): void {
    token.value = null
    user.value = null
    initialized.value = false
    clearStoredToken()
  }

  async function login(payload: LoginRequest): Promise<LoginResponse> {
    const data = await loginApi(payload)
    token.value = data.token
    setStoredToken(data.token)
    user.value = data.user
    initialized.value = true
    return data
  }

  async function fetchCurrentUser(): Promise<UserInfo | null> {
    if (!token.value) {
      user.value = null
      initialized.value = true
      return null
    }
    loadingProfile.value = true
    try {
      const currentUser = await getCurrentUserApi()
      user.value = currentUser
      initialized.value = true
      return currentUser
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        clearAuth()
        return null
      }
      throw error
    } finally {
      loadingProfile.value = false
    }
  }

  async function resolveLandingPath(): Promise<string> {
    if (!token.value) {
      return '/login'
    }
    if (!initialized.value || !user.value) {
      try {
        await fetchCurrentUser()
      } catch {
        clearAuth()
        return '/login'
      }
    }
    return token.value && user.value ? homePath.value : '/login'
  }

  function hasAnyRole(requiredRoles?: readonly RoleCode[]): boolean {
    if (!requiredRoles || requiredRoles.length === 0) {
      return true
    }
    return requiredRoles.some((role) => roles.value.includes(role))
  }

  function logout(): void {
    clearAuth()
  }

  return {
    token,
    user,
    initialized,
    loadingProfile,
    isAuthenticated,
    roles,
    homePath,
    clearAuth,
    login,
    fetchCurrentUser,
    resolveLandingPath,
    hasAnyRole,
    logout,
  }
})
