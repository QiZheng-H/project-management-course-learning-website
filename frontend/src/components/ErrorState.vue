<script setup lang="ts">
import type { Component } from 'vue'

defineProps<{
  code: string
  eyebrow: string
  title: string
  description: string
  icon: Component
}>()
</script>

<template>
  <div class="error-page">
    <div class="error-page__mesh" aria-hidden="true"></div>
    <div class="error-page__orb error-page__orb--top" aria-hidden="true"></div>
    <div class="error-page__orb error-page__orb--bottom" aria-hidden="true"></div>

    <header class="error-header">
      <router-link to="/" class="error-brand" aria-label="返回 SPM 平台入口">
        <span class="error-brand__mark" aria-hidden="true">S</span>
        <span class="error-brand__text">
          <strong>SPM</strong>
          <small>在线学习平台</small>
        </span>
      </router-link>
      <span class="error-header__status">SPM-8 · M1 功能迭代</span>
    </header>

    <main class="error-main">
      <div class="error-art" aria-hidden="true">
        <span class="error-art__halo"></span>
        <span class="error-art__code">{{ code }}</span>
        <span class="error-art__badge">
          <el-icon :size="27"><component :is="icon" /></el-icon>
        </span>
      </div>

      <section class="error-copy">
        <p class="error-copy__eyebrow">{{ eyebrow }}</p>
        <h1>{{ title }}</h1>
        <p class="error-copy__description">{{ description }}</p>
        <div class="error-actions">
          <slot />
        </div>
        <p class="error-copy__hint">SPM-8 · 软件项目管理在线学习平台</p>
      </section>
    </main>

    <footer class="error-footer">
      <span>HTTP {{ code }}</span>
      <span>如持续出现，请联系课程项目组</span>
    </footer>
  </div>
</template>

<style scoped>
.error-page {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: 0 clamp(24px, 5vw, 72px);
  overflow: hidden;
  background:
    radial-gradient(circle at 86% 16%, rgba(45, 212, 191, 0.13), transparent 25%),
    linear-gradient(145deg, #f8fafb 0%, #edf3f4 100%);
}

.error-page__mesh {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(15, 65, 75, 0.035) 1px, transparent 1px),
    linear-gradient(90deg, rgba(15, 65, 75, 0.035) 1px, transparent 1px);
  background-size: 70px 70px;
  mask-image: radial-gradient(ellipse at center, black 15%, transparent 75%);
  pointer-events: none;
}

.error-page__orb {
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
}

.error-page__orb--top {
  top: -250px;
  right: -150px;
  width: 590px;
  height: 590px;
  border: 1px solid rgba(15, 118, 110, 0.08);
  box-shadow:
    0 0 0 64px rgba(15, 118, 110, 0.022),
    0 0 0 128px rgba(15, 118, 110, 0.016);
}

.error-page__orb--bottom {
  bottom: -180px;
  left: -150px;
  width: 460px;
  height: 460px;
  background: radial-gradient(circle, rgba(94, 234, 212, 0.17), transparent 68%);
}

.error-header {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  width: 100%;
  max-width: 1240px;
  padding: 29px 0;
  margin: 0 auto;
}

.error-brand {
  display: inline-flex;
  align-items: center;
  gap: 11px;
  border-radius: 12px;
}

.error-brand__mark {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  color: #062a27;
  font-size: 22px;
  font-weight: 900;
  line-height: 1;
  background: linear-gradient(145deg, #ccfbf1 0%, #5eead4 50%, #2dd4bf 100%);
  border-radius: 12px;
  box-shadow: 0 8px 20px rgba(15, 118, 110, 0.18);
}

.error-brand__text {
  display: flex;
  flex-direction: column;
  line-height: 1.1;
}

.error-brand__text strong {
  color: #10233f;
  font-size: 17px;
  font-weight: 800;
  letter-spacing: 0.13em;
}

.error-brand__text small {
  margin-top: 4px;
  color: #8190a1;
  font-size: 10.5px;
  letter-spacing: 0.08em;
}

.error-header__status {
  padding: 7px 12px;
  color: #557a79;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.035em;
  background: rgba(255, 255, 255, 0.68);
  border: 1px solid #dceaea;
  border-radius: 999px;
}

.error-main {
  position: relative;
  z-index: 1;
  display: grid;
  flex: 1;
  grid-template-columns: minmax(0, 0.96fr) minmax(0, 1.04fr);
  align-items: center;
  gap: clamp(28px, 6vw, 102px);
  width: 100%;
  max-width: 1080px;
  padding: 24px 0 60px;
  margin: 0 auto;
}

.error-art {
  position: relative;
  display: grid;
  place-items: center;
  min-height: 380px;
}

.error-art__halo {
  position: absolute;
  width: 310px;
  height: 310px;
  background:
    radial-gradient(circle at 35% 30%, rgba(153, 246, 228, 0.5), transparent 42%),
    linear-gradient(140deg, rgba(15, 118, 110, 0.08), rgba(16, 35, 63, 0.02));
  border: 1px solid rgba(15, 118, 110, 0.09);
  border-radius: 43% 57% 54% 46% / 48% 42% 58% 52%;
  box-shadow: inset 0 0 60px rgba(255, 255, 255, 0.46);
  transform: rotate(-12deg);
}

.error-art__code {
  position: relative;
  z-index: 1;
  color: transparent;
  font-family: Georgia, "Times New Roman", "Songti SC", serif;
  font-size: clamp(124px, 16vw, 208px);
  font-weight: 700;
  line-height: 1;
  letter-spacing: -0.095em;
  text-indent: -0.055em;
  background: linear-gradient(145deg, #0f766e 0%, #10233f 86%);
  background-clip: text;
  -webkit-background-clip: text;
  filter: drop-shadow(0 18px 24px rgba(16, 35, 63, 0.13));
}

.error-art__badge {
  position: absolute;
  right: 12%;
  bottom: 13%;
  z-index: 2;
  display: grid;
  place-items: center;
  width: 68px;
  height: 68px;
  color: #073b37;
  background: linear-gradient(145deg, #ccfbf1, #5eead4);
  border: 4px solid rgba(248, 251, 251, 0.94);
  border-radius: 22px;
  box-shadow: 0 15px 30px rgba(15, 118, 110, 0.2);
  transform: rotate(7deg);
}

.error-copy {
  max-width: 500px;
}

.error-copy__eyebrow {
  margin: 0 0 17px;
  color: #0f766e;
  font-size: 10.5px;
  font-weight: 750;
  letter-spacing: 0.21em;
}

.error-copy h1 {
  margin: 0;
  color: #10233f;
  font-size: clamp(31px, 4vw, 47px);
  font-weight: 760;
  line-height: 1.28;
  letter-spacing: -0.035em;
}

.error-copy__description {
  max-width: 470px;
  margin: 20px 0 0;
  color: #66798e;
  font-size: 15px;
  line-height: 1.9;
}

.error-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 31px;
}

.error-actions :deep(.el-button) {
  height: 46px;
  padding: 0 21px;
  margin: 0;
  font-size: 13px;
  font-weight: 650;
  border-radius: 13px;
}

.error-actions :deep(.el-button--primary) {
  background: linear-gradient(135deg, #0f766e 0%, #0d9488 100%);
  border-color: transparent;
  box-shadow: 0 11px 24px rgba(13, 148, 136, 0.21);
}

.error-copy__hint {
  margin: 35px 0 0;
  color: #9aa9b7;
  font-size: 11px;
  letter-spacing: 0.045em;
}

.error-footer {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  width: 100%;
  max-width: 1240px;
  padding: 20px 0 25px;
  margin: 0 auto;
  color: #91a2b0;
  font-size: 10.5px;
  letter-spacing: 0.06em;
  border-top: 1px solid rgba(213, 225, 231, 0.7);
}

@media (max-width: 820px) {
  .error-main {
    grid-template-columns: 1fr;
    gap: 4px;
    justify-items: center;
    padding-top: 8px;
    text-align: center;
  }

  .error-art {
    width: 100%;
    min-height: 260px;
  }

  .error-art__halo {
    width: 228px;
    height: 228px;
  }

  .error-art__code {
    font-size: clamp(110px, 30vw, 158px);
  }

  .error-art__badge {
    right: calc(50% - 108px);
    bottom: 8%;
    width: 55px;
    height: 55px;
    border-radius: 18px;
  }

  .error-copy__description {
    margin-right: auto;
    margin-left: auto;
  }

  .error-actions {
    justify-content: center;
  }
}

@media (max-width: 520px) {
  .error-header__status {
    display: none;
  }

  .error-page {
    padding-right: 20px;
    padding-left: 20px;
  }

  .error-footer {
    flex-direction: column;
    gap: 7px;
    align-items: center;
    text-align: center;
  }
}
</style>
