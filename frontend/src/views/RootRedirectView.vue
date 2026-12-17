<script setup lang="ts">
import { onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()

onMounted(async () => {
  const target = await auth.resolveLandingPath()
  await router.replace(target)
})
</script>

<template>
  <div class="route-loading" role="status" aria-live="polite">
    <span class="route-loading__mark">SPM</span>
    <span class="route-loading__spinner" aria-hidden="true"></span>
    <p>正在确认登录状态…</p>
  </div>
</template>

<style scoped>
.route-loading {
  display: grid;
  place-items: center;
  align-content: center;
  gap: 16px;
  min-height: 100vh;
  color: #5d6e82;
  background:
    radial-gradient(circle at 50% 36%, rgba(15, 118, 110, 0.1), transparent 34%),
    #f3f6fa;
}

.route-loading__mark {
  display: grid;
  place-items: center;
  width: 68px;
  height: 68px;
  color: #062a27;
  font-size: 19px;
  font-weight: 800;
  letter-spacing: -0.04em;
  background: linear-gradient(145deg, #99f6e4, #2dd4bf);
  border-radius: 22px;
  box-shadow: 0 16px 36px rgba(15, 118, 110, 0.22);
}

.route-loading__spinner {
  width: 24px;
  height: 24px;
  border: 2.5px solid rgba(15, 118, 110, 0.16);
  border-top-color: #0f766e;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

.route-loading p {
  margin: 0;
  font-size: 14px;
  letter-spacing: 0.02em;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
