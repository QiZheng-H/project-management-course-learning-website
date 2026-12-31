import { createRouter, createWebHistory } from 'vue-router'
import { pinia } from '@/stores'
import { useAuthStore } from '@/stores/auth'
import { allAppRoutes } from './modules'

const router = createRouter({
  history: createWebHistory(),
  routes: allAppRoutes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach(async (to) => {
  const auth = useAuthStore(pinia)

  if (to.meta.requiresAuth) {
    if (!auth.token) {
      return { name: 'login', query: { redirect: to.fullPath } }
    }
    if (!auth.initialized) {
      try {
        await auth.fetchCurrentUser()
      } catch {
        auth.clearAuth()
        return { name: 'login', query: { redirect: to.fullPath, expired: '1' } }
      }
      if (!auth.token) {
        return { name: 'login', query: { redirect: to.fullPath, expired: '1' } }
      }
    }
    if (!auth.hasAnyRole(to.meta.roles)) {
      return { name: 'forbidden' }
    }
  }

  // 已登录用户访问登录/注册等访客页面时，直接回到对应角色的工作台。
  if ((to.name === 'login' || to.name === 'register') && auth.token) {
    if (!auth.initialized) {
      try {
        await auth.fetchCurrentUser()
      } catch {
        auth.clearAuth()
        return true
      }
    }
    if (auth.token && auth.user) {
      return auth.homePath
    }
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta.title
    ? `${to.meta.title} · SPM 在线学习平台`
    : 'SPM 在线学习平台'
})

export default router
