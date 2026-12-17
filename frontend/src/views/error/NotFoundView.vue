<script setup lang="ts">
import { useRouter } from 'vue-router'
import { Compass, House } from '@element-plus/icons-vue'
import ErrorState from '@/components/ErrorState.vue'

const router = useRouter()

async function returnToEntry(): Promise<void> {
  await router.replace('/')
}
</script>

<template>
  <ErrorState
    code="404"
    eyebrow="PAGE NOT FOUND · 页面不存在"
    title="这条路径没有内容"
    description="页面可能已调整，或地址输入有误。请返回平台入口，系统会根据登录状态带你前往登录页或对应工作台。"
    :icon="Compass"
  >
    <el-button type="primary" :icon="House" @click="returnToEntry">
      返回平台入口
    </el-button>
  </ErrorState>
</template>
