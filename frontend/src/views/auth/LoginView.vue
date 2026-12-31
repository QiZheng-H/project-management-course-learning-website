<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import {
  ArrowRight,
  CircleCheckFilled,
  InfoFilled,
  Lock,
  User,
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import type { LoginRequest } from '@/types/auth'
import { getErrorMessage } from '@/utils/request'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const formRef = ref<FormInstance>()
// 从注册页返回时保留（后端规范化后的）用户名，用户只需输入密码即可登录。
const prefilledUsername =
  typeof route.query.username === 'string' ? route.query.username.slice(0, 64) : ''
const form = reactive<LoginRequest>({
  username: prefilledUsername,
  password: '',
})
const rules: FormRules<LoginRequest> = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}
const submitting = ref(false)
const errorMessage = ref('')
const sessionExpired = computed(() => route.query.expired === '1')
const registrationSucceeded = computed(() => route.query.registered === '1')

const foundations = [
  {
    title: '身份认证链路已打通',
    description: 'JWT 无状态登录、BCrypt 密码校验与角色路由。',
  },
  {
    title: '数据基线可自动迁移',
    description: 'H2 嵌入式文件数据库由 Flyway 在空库上自动初始化。',
  },
  {
    title: '阶段边界清晰',
    description: '课程、题库、测验与成绩等 M1 能力已分角色开放；未开放项如实标注。',
  },
]

function clearError(): void {
  if (errorMessage.value) {
    errorMessage.value = ''
  }
}

async function handleSubmit(): Promise<void> {
  if (!formRef.value || submitting.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  submitting.value = true
  errorMessage.value = ''
  try {
    await auth.login({
      username: form.username.trim(),
      password: form.password,
    })
    ElMessage.success('登录成功')
    await router.replace(auth.homePath)
  } catch (error) {
    errorMessage.value = getErrorMessage(error, '登录失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <main class="login-page">
    <section class="showcase" aria-label="SPM 平台简介">
      <div class="showcase__grid" aria-hidden="true"></div>
      <div class="showcase__orb showcase__orb--one" aria-hidden="true"></div>
      <div class="showcase__orb showcase__orb--two" aria-hidden="true"></div>

      <header class="showcase__brand">
        <span class="brand-mark" aria-hidden="true">S</span>
        <div>
          <strong>SPM</strong>
          <span>软件项目管理在线学习平台</span>
        </div>
      </header>

      <div class="showcase__content">
        <p class="showcase__eyebrow">SOFTWARE PROJECT MANAGEMENT · SPM-8</p>
        <h1>
          把项目管理的<br />
          <span>每一步实践</span>，<br />
          放进真实的学习现场。
        </h1>
        <p class="showcase__lead">
          一个清晰、克制的课程学习空间，连接课程内容、在线小测验与教师确认后的成绩反馈。
        </p>

        <ul class="foundations">
          <li v-for="item in foundations" :key="item.title">
            <span class="foundations__icon">
              <el-icon :size="17"><CircleCheckFilled /></el-icon>
            </span>
            <div>
              <strong>{{ item.title }}</strong>
              <p>{{ item.description }}</p>
            </div>
          </li>
        </ul>
      </div>

      <footer class="showcase__footer">
        <span>SPM-8 · M1 功能迭代</span>
        <span>BUILD 0.1.0</span>
      </footer>
    </section>

    <section class="login-panel">
      <div class="login-panel__glow" aria-hidden="true"></div>
      <div class="login-card">
        <div class="login-card__meta">
          <span class="env-pill"><i aria-hidden="true"></i>本地开发环境</span>
          <span class="login-card__mini-mark" aria-hidden="true">SPM</span>
        </div>

        <header class="login-card__header">
          <h2>欢迎回来</h2>
          <p>使用课程账号登录，系统将按你的角色进入对应工作台。</p>
        </header>

        <el-alert
          v-if="registrationSucceeded && !errorMessage"
          class="login-alert"
          title="注册成功，请使用新账号登录。"
          type="success"
          :closable="false"
          show-icon
        />
        <el-alert
          v-if="sessionExpired && !registrationSucceeded && !errorMessage"
          class="login-alert"
          title="登录状态已失效，请重新登录。"
          type="info"
          :closable="false"
          show-icon
        />
        <el-alert
          v-if="errorMessage"
          class="login-alert"
          :title="errorMessage"
          type="error"
          :closable="false"
          show-icon
        />

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          size="large"
          class="login-form"
          @submit.prevent="handleSubmit"
        >
          <el-form-item label="用户名" prop="username">
            <el-input
              v-model="form.username"
              :prefix-icon="User"
              placeholder="请输入用户名"
              autocomplete="username"
              maxlength="64"
              clearable
              @input="clearError"
            />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              :prefix-icon="Lock"
              type="password"
              placeholder="请输入密码"
              autocomplete="current-password"
              maxlength="64"
              show-password
              @input="clearError"
            />
          </el-form-item>
          <el-button
            class="login-submit"
            type="primary"
            native-type="submit"
            :loading="submitting"
          >
            <span>{{ submitting ? '正在验证身份…' : '登录并进入工作台' }}</span>
            <el-icon v-if="!submitting"><ArrowRight /></el-icon>
          </el-button>
        </el-form>

        <p class="login-switch">
          没有账号？
          <router-link class="login-switch__link" :to="{ name: 'register' }">去注册</router-link>
        </p>

        <div class="login-hint">
          <el-icon :size="16"><InfoFilled /></el-icon>
          <p>演示账号与启动方式见仓库 README。登录后按角色显示已开放的业务菜单。</p>
        </div>

        <footer class="login-card__footer">
          <span>SPM 在线学习平台</span>
          <span>JWT · BCrypt · 角色权限</span>
        </footer>
      </div>
      <p class="login-panel__caption">SPM-8 · 项目管理与过程实践课程项目</p>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  display: grid;
  grid-template-columns: minmax(0, 1.08fr) minmax(440px, 0.92fr);
  min-height: 100vh;
  background: #f4f7f9;
}

.showcase {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: 42px clamp(36px, 5vw, 76px) 34px;
  overflow: hidden;
  color: #effcf9;
  background:
    radial-gradient(circle at 88% 8%, rgba(45, 212, 191, 0.25), transparent 28%),
    radial-gradient(circle at 8% 92%, rgba(14, 116, 144, 0.32), transparent 34%),
    linear-gradient(148deg, #071a2e 0%, #0a2435 46%, #0c333b 100%);
}

.showcase__grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(153, 246, 228, 0.07) 1px, transparent 1px),
    linear-gradient(90deg, rgba(153, 246, 228, 0.07) 1px, transparent 1px);
  background-size: 72px 72px;
  mask-image: linear-gradient(to bottom, rgba(0, 0, 0, 0.86), transparent 86%);
  pointer-events: none;
}

.showcase__orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(2px);
  pointer-events: none;
}

.showcase__orb--one {
  top: 11%;
  right: -110px;
  width: 360px;
  height: 360px;
  border: 1px solid rgba(94, 234, 212, 0.2);
  box-shadow:
    0 0 0 44px rgba(94, 234, 212, 0.035),
    0 0 0 88px rgba(94, 234, 212, 0.025);
}

.showcase__orb--two {
  bottom: -150px;
  left: -95px;
  width: 330px;
  height: 330px;
  background: radial-gradient(circle, rgba(45, 212, 191, 0.16), transparent 68%);
}

.showcase__brand {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 13px;
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 46px;
  height: 46px;
  color: #052e2b;
  font-size: 25px;
  font-weight: 900;
  line-height: 1;
  background: linear-gradient(145deg, #ccfbf1 0%, #5eead4 45%, #2dd4bf 100%);
  border-radius: 14px;
  box-shadow: 0 10px 28px rgba(45, 212, 191, 0.24);
}

.showcase__brand div {
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.showcase__brand strong {
  font-size: 19px;
  letter-spacing: 0.15em;
}

.showcase__brand span:last-child {
  color: rgba(223, 247, 243, 0.66);
  font-size: 12px;
  letter-spacing: 0.08em;
}

.showcase__content {
  position: relative;
  z-index: 1;
  width: min(620px, 96%);
  margin: auto 0;
  padding: 52px 0 46px;
}

.showcase__eyebrow {
  margin: 0 0 25px;
  color: #5eead4;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.21em;
}

.showcase h1 {
  margin: 0;
  font-family: "Noto Serif SC", "Songti SC", "STSong", "SimSun", Georgia, serif;
  font-size: clamp(39px, 4.25vw, 63px);
  font-weight: 700;
  line-height: 1.27;
  letter-spacing: -0.025em;
  text-wrap: balance;
}

.showcase h1 span {
  color: #5eead4;
}

.showcase__lead {
  width: min(510px, 96%);
  margin: 25px 0 0;
  color: rgba(226, 244, 242, 0.72);
  font-size: 15px;
  line-height: 1.9;
}

.foundations {
  display: grid;
  gap: 15px;
  width: min(530px, 100%);
  padding: 0;
  margin: 36px 0 0;
  list-style: none;
}

.foundations li {
  display: flex;
  align-items: flex-start;
  gap: 13px;
}

.foundations__icon {
  display: grid;
  flex: 0 0 auto;
  place-items: center;
  width: 30px;
  height: 30px;
  margin-top: 1px;
  color: #5eead4;
  background: rgba(94, 234, 212, 0.11);
  border: 1px solid rgba(94, 234, 212, 0.14);
  border-radius: 10px;
}

.foundations strong {
  display: block;
  color: #edfffc;
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.foundations p {
  margin: 4px 0 0;
  color: rgba(214, 238, 237, 0.58);
  font-size: 12.5px;
  line-height: 1.6;
}

.showcase__footer {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  color: rgba(204, 235, 233, 0.43);
  font-size: 11px;
  letter-spacing: 0.1em;
}

.login-panel {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 42px 30px 26px;
  overflow: hidden;
  background:
    radial-gradient(circle at 82% 16%, rgba(153, 246, 228, 0.22), transparent 27%),
    linear-gradient(160deg, #f8fafb 0%, #eff5f5 100%);
}

.login-panel__glow {
  position: absolute;
  right: -90px;
  bottom: -100px;
  width: 330px;
  height: 330px;
  background: radial-gradient(circle, rgba(45, 212, 191, 0.1), transparent 68%);
  pointer-events: none;
}

.login-card {
  position: relative;
  z-index: 1;
  width: min(460px, 100%);
  padding: clamp(30px, 4vw, 43px);
  background: rgba(255, 255, 255, 0.92);
  border: 1px solid rgba(255, 255, 255, 0.9);
  border-radius: 28px;
  box-shadow:
    0 32px 80px rgba(16, 47, 62, 0.12),
    0 2px 8px rgba(16, 47, 62, 0.04);
  backdrop-filter: blur(16px);
}

.login-card__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 33px;
}

.env-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 11px;
  color: #34645e;
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.02em;
  background: #eef9f6;
  border: 1px solid #d9f0ea;
  border-radius: 999px;
}

.env-pill i {
  width: 6px;
  height: 6px;
  background: #14b8a6;
  border-radius: 50%;
  box-shadow: 0 0 0 3px rgba(20, 184, 166, 0.13);
}

.login-card__mini-mark {
  color: #a6b6bf;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: 0.16em;
}

.login-card__header h2 {
  margin: 0;
  color: #10233f;
  font-size: clamp(29px, 3vw, 36px);
  font-weight: 750;
  line-height: 1.25;
  letter-spacing: -0.035em;
}

.login-card__header p {
  margin: 12px 0 0;
  color: #6a7b8f;
  font-size: 14px;
  line-height: 1.75;
}

.login-alert {
  margin-top: 20px;
  border-radius: 12px;
}

.login-alert :deep(.el-alert__title) {
  line-height: 1.55;
}

.login-form {
  margin-top: 27px;
}

.login-form :deep(.el-form-item) {
  margin-bottom: 21px;
}

.login-form :deep(.el-form-item__label) {
  padding-bottom: 8px;
  color: #263c54;
  font-size: 13px;
  font-weight: 650;
  line-height: 1.3;
}

.login-form :deep(.el-input__wrapper) {
  min-height: 48px;
  padding: 1px 14px;
  background: #f8fafb;
  border-radius: 13px;
  box-shadow: 0 0 0 1px #dfe8ec inset;
  transition:
    box-shadow 0.2s ease,
    background-color 0.2s ease;
}

.login-form :deep(.el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px #b9cece inset;
}

.login-form :deep(.el-input__wrapper.is-focus) {
  background: #ffffff;
  box-shadow:
    0 0 0 1px #0f766e inset,
    0 0 0 4px rgba(15, 118, 110, 0.09);
}

.login-form :deep(.el-input__inner) {
  color: #152a43;
  font-size: 14.5px;
}

.login-form :deep(.el-input__inner::placeholder) {
  color: #98a6b7;
}

.login-form :deep(.el-input__prefix) {
  color: #7c919e;
  font-size: 17px;
}

.login-submit {
  display: flex;
  width: 100%;
  height: 52px;
  margin-top: 7px;
  font-size: 15px;
  font-weight: 650;
  letter-spacing: 0.025em;
  background: linear-gradient(135deg, #0f766e 0%, #0d9488 100%);
  border: none;
  border-radius: 14px;
  box-shadow: 0 12px 27px rgba(13, 148, 136, 0.23);
  transition:
    transform 0.2s ease,
    box-shadow 0.2s ease,
    filter 0.2s ease;
}

.login-submit:hover,
.login-submit:focus-visible {
  background: linear-gradient(135deg, #0b665f 0%, #0f8d82 100%);
  box-shadow: 0 15px 32px rgba(13, 148, 136, 0.3);
  transform: translateY(-1px);
}

.login-submit.is-loading {
  transform: none;
}

.login-submit span {
  margin-right: 8px;
}

.login-submit .el-icon {
  transition: transform 0.2s ease;
}

.login-submit:hover .el-icon {
  transform: translateX(3px);
}

.login-switch {
  margin: 15px 0 0;
  color: #6a7b8f;
  font-size: 13px;
  text-align: center;
}

.login-switch__link {
  color: #0f766e;
  font-weight: 650;
  border-radius: 4px;
  transition: color 0.2s ease;
}

.login-switch__link:hover,
.login-switch__link:focus-visible {
  color: #0b5d57;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.login-hint {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  padding: 13px 14px;
  margin-top: 16px;
  color: #687b8f;
  background: #f5f8fa;
  border: 1px solid #edf1f4;
  border-radius: 12px;
}

.login-hint .el-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  color: #7d9b9b;
}

.login-hint p {
  margin: 0;
  font-size: 12px;
  line-height: 1.7;
}

.login-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 22px;
  margin-top: 26px;
  color: #9ba8b7;
  font-size: 10.5px;
  letter-spacing: 0.045em;
  border-top: 1px solid #edf1f4;
}

.login-panel__caption {
  position: relative;
  z-index: 1;
  margin: 23px 0 0;
  color: #8c9dab;
  font-size: 11.5px;
  letter-spacing: 0.04em;
}

@media (max-width: 1060px) {
  .login-page {
    grid-template-columns: minmax(0, 0.92fr) minmax(430px, 1.08fr);
  }

  .showcase {
    padding-right: 38px;
    padding-left: 38px;
  }

  .showcase h1 {
    font-size: clamp(35px, 4.5vw, 48px);
  }
}

@media (max-width: 860px) {
  .login-page {
    display: flex;
    min-height: 100vh;
  }

  .showcase {
    display: none;
  }

  .login-panel {
    flex: 1;
    justify-content: center;
    width: 100%;
    min-height: 100vh;
    padding: 30px 20px 24px;
  }
}

@media (max-width: 460px) {
  .login-card {
    padding: 28px 23px;
    border-radius: 23px;
  }

  .login-card__meta {
    margin-bottom: 27px;
  }

  .login-card__footer {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
