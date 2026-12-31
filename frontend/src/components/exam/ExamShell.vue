<script setup lang="ts">
import { computed, type Component } from 'vue'
import { ArrowLeft, Reading, Tickets } from '@element-plus/icons-vue'

const props = withDefaults(defineProps<{
  roleLabel: string
  title: string
  subtitle: string
  backTo: string
  active?: 'exam' | 'grade'
  eyebrow?: string
  icon?: Component
  backLabel?: string
}>(), {
  eyebrow: 'SPM · 在线小测验',
})

const headingIcon = computed<Component>(() => {
  if (props.icon) {
    return props.icon
  }
  return props.active === 'grade' ? Tickets : Reading
})

const backText = computed(() => props.backLabel ?? `返回${props.roleLabel}工作台`)
</script>

<template>
  <div class="exam-page">
    <header class="exam-topbar">
      <router-link :to="backTo" class="exam-brand">
        <span class="exam-brand__mark">S</span>
        <span>
          <strong>SPM</strong>
          <small>在线学习平台</small>
        </span>
      </router-link>
      <div class="exam-nav">
        <router-link
          v-if="active === 'exam'"
          :to="backTo"
          class="exam-nav__back"
        >
          <el-icon><ArrowLeft /></el-icon>
          {{ backText }}
        </router-link>
        <router-link v-else :to="backTo" class="exam-nav__back">
          <el-icon><ArrowLeft /></el-icon>
          {{ backText }}
        </router-link>
        <span class="exam-nav__role">{{ roleLabel }}端</span>
      </div>
    </header>

    <main class="exam-main">
      <section class="exam-heading">
        <div>
          <p>{{ eyebrow }}</p>
          <h1>{{ title }}</h1>
          <span>{{ subtitle }}</span>
        </div>
        <div class="exam-heading__icon">
          <el-icon :size="28"><component :is="headingIcon" /></el-icon>
        </div>
      </section>
      <slot />
    </main>
  </div>
</template>

<style>
.exam-page {
  min-height: 100vh;
  color: #16253b;
  background: #f3f6fa;
}

.exam-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: min(1180px, calc(100% - 40px));
  padding: 22px 0;
  margin: 0 auto;
}

.exam-brand {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.exam-brand__mark {
  display: grid;
  place-items: center;
  width: 36px;
  height: 36px;
  color: #062a27;
  font-size: 20px;
  font-weight: 900;
  background: linear-gradient(145deg, #ccfbf1, #5eead4);
  border-radius: 10px;
}

.exam-brand span:last-child {
  display: flex;
  flex-direction: column;
  line-height: 1.1;
}

.exam-brand strong {
  font-size: 16px;
  letter-spacing: 0.12em;
}

.exam-brand small {
  margin-top: 3px;
  color: #7b8999;
  font-size: 10px;
}

.exam-nav {
  display: flex;
  align-items: center;
  gap: 14px;
}

.exam-nav__back {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: #526477;
  font-size: 13px;
}

.exam-nav__role {
  padding: 6px 11px;
  color: #0f766e;
  font-size: 11px;
  font-weight: 700;
  background: #e9f7f5;
  border: 1px solid #c6e7e3;
  border-radius: 999px;
}

.exam-main {
  width: min(1180px, calc(100% - 40px));
  padding-bottom: 54px;
  margin: 0 auto;
}

.exam-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 28px 31px;
  margin-bottom: 20px;
  color: #fff;
  background: linear-gradient(125deg, #10233f, #0f5f62);
  border-radius: 14px;
}

.exam-heading p {
  margin: 0 0 7px;
  color: #8ee8de;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.12em;
}

.exam-heading h1 {
  margin: 0 0 7px;
  font-size: 26px;
}

.exam-heading span {
  color: #c7d4df;
  font-size: 13px;
}

.exam-heading__icon {
  display: grid;
  place-items: center;
  width: 58px;
  height: 58px;
  background: rgba(255, 255, 255, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.17);
  border-radius: 16px;
}

.exam-panel {
  padding: 22px;
  margin-bottom: 18px;
  background: #fff;
  border: 1px solid #e2e9f0;
  border-radius: 12px;
  box-shadow: 0 8px 24px rgba(16, 35, 63, 0.04);
}

.exam-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.exam-panel__head h2 {
  margin: 0;
  font-size: 18px;
}

.exam-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 15px;
}

.exam-empty {
  padding: 28px 10px;
  color: #7a8999;
  text-align: center;
}

.exam-muted {
  color: #708092;
  font-size: 12px;
}

.exam-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.exam-summary-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.exam-summary-card {
  padding: 12px 14px;
  background: #f7f9fb;
  border: 1px solid #e4eaf0;
  border-radius: 9px;
}

.exam-summary-card small {
  display: block;
  margin-bottom: 5px;
  color: #7a8999;
}

.exam-summary-card strong {
  font-size: 18px;
}

@media (max-width: 720px) {
  .exam-topbar {
    align-items: flex-start;
  }

  .exam-heading {
    padding: 22px;
  }

  .exam-heading__icon {
    display: none;
  }
}
</style>
