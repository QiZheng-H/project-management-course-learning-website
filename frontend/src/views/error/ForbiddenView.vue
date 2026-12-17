<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { House, Lock, SwitchButton } from '@element-plus/icons-vue'
import ErrorState from '@/components/ErrorState.vue'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()
const isLoggedIn = computed(() => Boolean(auth.token && auth.user))

async function returnToWorkbench(): Promise<void> {
  await router.replace(isLoggedIn.value ? auth.homePath : '/login')
}

async function switchAccount(): Promise<void> {
  auth.logout()
  await router.replace({ name: 'login' })
}
</script>

<template>
  <ErrorState
    code="403"
    eyebrow="ACCESS DENIED · 无权访问"
    title="此处暂不对你开放"
    description="当前账号没有访问该页面的权限。前端路由守卫已在进入前拦截；涉及数据的接口仍会由后端校验角色与数据归属。"
    :icon="Lock"
  >
    <el-button type="primary" :icon="House" @click="returnToWorkbench">
      {{ isLoggedIn ? '返回我的工作台' : '前往登录' }}
    </el-button>
    <el-button v-if="isLoggedIn" :icon="SwitchButton" @click="switchAccount">
      切换账号
    </el-button>
  </ErrorState>
</template>
