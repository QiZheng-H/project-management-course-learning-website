import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import '@/styles/main.css'
import App from '@/App.vue'
import router from '@/router'
import { pinia } from '@/stores'
import { useAuthStore } from '@/stores/auth'
import { registerAuthErrorHandlers } from '@/utils/request'

registerAuthErrorHandlers({
  async onUnauthorized() {
    const auth = useAuthStore(pinia)
    auth.clearAuth()
    const current = router.currentRoute.value
    // 首次进入页面时路由尚未确认，此时由路由守卫接管跳转，避免重复导航。
    if (!current.name || current.name === 'login') {
      return
    }
    const query = current.meta.requiresAuth
      ? { redirect: current.fullPath, expired: '1' }
      : { expired: '1' }
    await router.replace({ name: 'login', query })
  },
  async onForbidden() {
    const current = router.currentRoute.value
    if (current.name && current.name !== 'forbidden' && current.name !== 'login') {
      await router.replace({ name: 'forbidden' })
    }
  },
})

const app = createApp(App)
app.use(pinia)
app.use(router)
app.use(ElementPlus, { locale: zhCn })
app.mount('#app')
