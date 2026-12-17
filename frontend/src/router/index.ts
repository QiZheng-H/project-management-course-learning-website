import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { pinia } from '@/stores'
import { useAuthStore } from '@/stores/auth'

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'root',
    component: () => import('@/views/RootRedirectView.vue'),
    meta: { title: '正在进入' },
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/auth/LoginView.vue'),
    meta: { title: '登录' },
  },
  {
    path: '/student',
    name: 'student-workbench',
    component: () => import('@/views/student/StudentWorkbenchView.vue'),
    meta: { requiresAuth: true, roles: ['STUDENT'], title: '学员工作台' },
  },
  {
    path: '/teacher',
    name: 'teacher-workbench',
    component: () => import('@/views/teacher/TeacherWorkbenchView.vue'),
    meta: { requiresAuth: true, roles: ['TEACHER'], title: '教师工作台' },
  },
  {
    path: '/admin',
    name: 'admin-workbench',
    component: () => import('@/views/admin/AdminWorkbenchView.vue'),
    meta: { requiresAuth: true, roles: ['ADMIN'], title: '管理员工作台' },
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('@/views/error/ForbiddenView.vue'),
    meta: { title: '无权访问' },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/error/NotFoundView.vue'),
    meta: { title: '页面不存在' },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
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

  if (to.name === 'login' && auth.token) {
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
