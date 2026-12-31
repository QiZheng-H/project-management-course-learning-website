<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import {
  ArrowRight,
  CircleCheckFilled,
  InfoFilled,
  Lock,
  Postcard,
  User,
} from '@element-plus/icons-vue'
import { registerApi } from '@/api/auth'
import type { RegisterRequest } from '@/types/auth'
import { getErrorMessage } from '@/utils/request'

/** 确认密码只用于前端体验校验，不随注册请求提交给后端。 */
interface RegisterForm extends RegisterRequest {
  confirmPassword: string
}

type RuleCallback = (error?: string | Error) => void

// 与后端 RegisterRequest 的校验规则保持一致；后端仍是最终权威校验。
const USERNAME_PATTERN = /^[A-Za-z][A-Za-z0-9_]{3,31}$/
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d)[\x21-\x7E]{8,64}$/

const router = useRouter()
const formRef = ref<FormInstance>()
const form = reactive<RegisterForm>({
  username: '',
  displayName: '',
  password: '',
  confirmPassword: '',
})

function validateUsername(_rule: unknown, value: unknown, callback: RuleCallback): void {
  const username = typeof value === 'string' ? value.trim() : ''
  if (!username) {
    callback(new Error('请输入用户名'))
  } else if (!USERNAME_PATTERN.test(username)) {
    callback(new Error('用户名须以字母开头，长度为 4-32 位，仅可包含字母、数字和下划线'))
  } else {
    callback()
  }
}

function validateDisplayName(_rule: unknown, value: unknown, callback: RuleCallback): void {
  const displayName = typeof value === 'string' ? value.trim() : ''
  if (!displayName) {
    callback(new Error('请输入展示名称'))
  } else if (displayName.length > 100) {
    callback(new Error('展示名称长度不能超过 100 个字符'))
  } else {
    callback()
  }
}

function validatePassword(_rule: unknown, value: unknown, callback: RuleCallback): void {
  const password = typeof value === 'string' ? value : ''
  if (!password) {
    callback(new Error('请输入密码'))
  } else if (!PASSWORD_PATTERN.test(password)) {
    callback(new Error('密码须为 8-64 位可见 ASCII 字符，至少包含字母和数字，不允许空白'))
  } else {
    callback()
  }
}

function validateConfirmPassword(_rule: unknown, value: unknown, callback: RuleCallback): void {
  const confirmPassword = typeof value === 'string' ? value : ''
  if (!confirmPassword) {
    callback(new Error('请再次输入密码'))
  } else if (confirmPassword !== form.password) {
    callback(new Error('两次输入的密码不一致'))
  } else {
    callback()
  }
}

const rules: FormRules<RegisterForm> = {
  username: [{ validator: validateUsername, trigger: 'blur' }],
  displayName: [{ validator: validateDisplayName, trigger: 'blur' }],
  password: [{ validator: validatePassword, trigger: 'blur' }],
  confirmPassword: [{ validator: validateConfirmPassword, trigger: 'blur' }],
}

const submitting = ref(false)
const errorMessage = ref('')

const foundations = [
  {
    title: '只创建学员身份',
    description: '自助注册固定授予 STUDENT 角色，不能通过注册获得教师或管理员权限。',
  },
  {
    title: '密码以哈希形式保存',
    description: '密码以 BCrypt 哈希入库，不保存明文、不回显，也不会写入日志。',
  },
  {
    title: '注册完成后手动登录',
    description: '注册成功不会自动登录，系统会返回登录页并保留你的用户名。',
  },
]

function clearError(): void {
  if (errorMessage.value) {
    errorMessage.value = ''
  }
}

function handleInput(field: keyof RegisterForm): void {
  clearError()
  formRef.value?.clearValidate(field)
}

function handlePasswordInput(): void {
  clearError()
  formRef.value?.clearValidate('password')
  // 确认密码已填写时随密码变化即时复核，避免“不一致”提示残留。
  if (form.confirmPassword) {
    formRef.value?.validateField('confirmPassword').catch(() => undefined)
  }
}

async function handleSubmit(): Promise<void> {
  if (!formRef.value || submitting.value) {
    return
  }
  // 先置为提交中，确保校验与请求期间重复点击或回车不会再次发起注册。
  submitting.value = true
  errorMessage.value = ''
  try {
    const valid = await formRef.value.validate().catch(() => false)
    if (!valid) {
      return
    }
    const registered = await registerApi({
      username: form.username.trim(),
      displayName: form.displayName.trim(),
      password: form.password,
    })
    ElMessage.success('注册成功，请使用新账号登录')
    // 不写入令牌、不自动登录：回到登录页并带上后端规范化后的用户名与成功标记。
    await router.replace({
      name: 'login',
      query: { username: registered.username, registered: '1' },
    })
  } catch (error) {
    errorMessage.value = getErrorMessage(error, '注册失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <main class="register-page">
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
        <p class="showcase__eyebrow">STUDENT SELF-REGISTRATION · SPM-8</p>
        <h1>
          注册学员账号，<br />
          <span>从今天开始</span>，<br />
          把学习落到实处。
        </h1>
        <p class="showcase__lead">
          一个账号连接课程学习、在线小测与教师确认后的成绩反馈；自助注册只面向学员开放，教师与管理员账号不在此创建。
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

    <section class="register-panel">
      <div class="register-panel__glow" aria-hidden="true"></div>
      <div class="register-card">
        <div class="register-card__meta">
          <span class="env-pill"><i aria-hidden="true"></i>学员自助注册</span>
          <span class="register-card__mini-mark" aria-hidden="true">SPM</span>
        </div>

        <header class="register-card__header">
          <h2>创建学员账号</h2>
          <p>填写以下信息完成注册。自助注册仅创建学员账号，注册成功后需返回登录页手动登录。</p>
        </header>

        <el-alert
          v-if="errorMessage"
          class="register-alert"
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
          class="register-form"
          scroll-to-error
          @submit.prevent="handleSubmit"
        >
          <el-form-item prop="username">
            <template #label>
              <span class="field-label">
                <span>用户名</span>
                <span class="field-label__hint" aria-hidden="true">4-32 位，字母开头</span>
              </span>
            </template>
            <el-input
              v-model="form.username"
              :prefix-icon="User"
              name="username"
              placeholder="例如：student02"
              autocomplete="username"
              maxlength="32"
              clearable
              @input="handleInput('username')"
            />
          </el-form-item>

          <el-form-item prop="displayName">
            <template #label>
              <span class="field-label">
                <span>展示名称</span>
                <span class="field-label__hint" aria-hidden="true">1-100 个字符</span>
              </span>
            </template>
            <el-input
              v-model="form.displayName"
              :prefix-icon="Postcard"
              name="displayName"
              placeholder="例如：新同学"
              autocomplete="nickname"
              maxlength="100"
              clearable
              @input="handleInput('displayName')"
            />
          </el-form-item>

          <el-form-item prop="password">
            <template #label>
              <span class="field-label">
                <span>密码</span>
                <span class="field-label__hint" aria-hidden="true">8-64 位，含字母和数字</span>
              </span>
            </template>
            <el-input
              v-model="form.password"
              :prefix-icon="Lock"
              name="password"
              type="password"
              placeholder="请输入密码"
              autocomplete="new-password"
              maxlength="64"
              show-password
              @input="handlePasswordInput"
            />
          </el-form-item>

          <el-form-item prop="confirmPassword">
            <template #label>
              <span class="field-label">
                <span>确认密码</span>
                <span class="field-label__hint" aria-hidden="true">与密码保持一致</span>
              </span>
            </template>
            <el-input
              v-model="form.confirmPassword"
              :prefix-icon="Lock"
              name="confirmPassword"
              type="password"
              placeholder="请再次输入密码"
              autocomplete="new-password"
              maxlength="64"
              show-password
              @input="handleInput('confirmPassword')"
            />
          </el-form-item>

          <el-button
            class="register-submit"
            type="primary"
            native-type="submit"
            :loading="submitting"
          >
            <span>{{ submitting ? '正在创建账号…' : '创建学员账号' }}</span>
            <el-icon v-if="!submitting"><ArrowRight /></el-icon>
          </el-button>
        </el-form>

        <p class="register-switch">
          已有账号？<router-link class="register-switch__link" :to="{ name: 'login' }">去登录</router-link>
        </p>

        <div class="register-hint">
          <el-icon :size="16"><InfoFilled /></el-icon>
          <p>
            用户名不区分大小写，保存时统一转为小写；密码须为 8-64 位可见 ASCII 字符，至少包含字母和数字，不允许空白。注册成功后不会自动登录。
          </p>
        </div>

        <footer class="register-card__footer">
          <span>SPM 在线学习平台</span>
          <span>STUDENT · BCrypt · JWT</span>
        </footer>
      </div>
      <p class="register-panel__caption">SPM-8 · 项目管理与过程实践课程项目</p>
    </section>
  </main>
</template>

<style scoped>
.register-page {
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
  padding: 46px 0 42px;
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

.register-panel {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 34px 30px 24px;
  overflow: hidden;
  background:
    radial-gradient(circle at 82% 16%, rgba(153, 246, 228, 0.22), transparent 27%),
    linear-gradient(160deg, #f8fafb 0%, #eff5f5 100%);
}

.register-panel__glow {
  position: absolute;
  right: -90px;
  bottom: -100px;
  width: 330px;
  height: 330px;
  background: radial-gradient(circle, rgba(45, 212, 191, 0.1), transparent 68%);
  pointer-events: none;
}

.register-card {
  position: relative;
  z-index: 1;
  width: min(472px, 100%);
  padding: clamp(28px, 3.1vw, 38px);
  background: rgba(255, 255, 255, 0.92);
  border: 1px solid rgba(255, 255, 255, 0.9);
  border-radius: 28px;
  box-shadow:
    0 32px 80px rgba(16, 47, 62, 0.12),
    0 2px 8px rgba(16, 47, 62, 0.04);
  backdrop-filter: blur(16px);
}

.register-card__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 24px;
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

.register-card__mini-mark {
  color: #a6b6bf;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: 0.16em;
}

.register-card__header h2 {
  margin: 0;
  color: #10233f;
  font-size: clamp(27px, 2.7vw, 33px);
  font-weight: 750;
  line-height: 1.25;
  letter-spacing: -0.03em;
}

.register-card__header p {
  margin: 11px 0 0;
  color: #6a7b8f;
  font-size: 13.5px;
  line-height: 1.75;
}

.register-alert {
  margin-top: 18px;
  border-radius: 12px;
}

.register-alert :deep(.el-alert__title) {
  line-height: 1.55;
}

.register-form {
  margin-top: 22px;
}

.register-form :deep(.el-form-item) {
  margin-bottom: 18px;
}

.register-form :deep(.el-form-item .el-form-item__label) {
  display: flex;
  width: 100%;
  height: auto;
  padding-bottom: 7px;
  margin-bottom: 0;
  color: #263c54;
  font-size: 13px;
  font-weight: 650;
  line-height: 1.35;
}

.field-label {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
}

.field-label__hint {
  color: #93a3b1;
  font-size: 11.5px;
  font-weight: 500;
  letter-spacing: 0.01em;
  white-space: nowrap;
}

.register-form :deep(.el-form-item__error) {
  position: static;
  flex: 0 0 100%;
  width: 100%;
  padding-top: 4px;
  font-size: 12px;
  line-height: 1.45;
}

.register-form :deep(.el-input__wrapper) {
  min-height: 47px;
  padding: 1px 14px;
  background: #f8fafb;
  border-radius: 13px;
  box-shadow: 0 0 0 1px #dfe8ec inset;
  transition:
    box-shadow 0.2s ease,
    background-color 0.2s ease;
}

.register-form :deep(.el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px #b9cece inset;
}

.register-form :deep(.el-input__wrapper.is-focus) {
  background: #ffffff;
  box-shadow:
    0 0 0 1px #0f766e inset,
    0 0 0 4px rgba(15, 118, 110, 0.09);
}

.register-form :deep(.el-input__inner) {
  color: #152a43;
  font-size: 14.5px;
}

.register-form :deep(.el-input__inner::placeholder) {
  color: #98a6b7;
}

.register-form :deep(.el-input__prefix) {
  color: #7c919e;
  font-size: 17px;
}

.register-submit {
  display: flex;
  width: 100%;
  height: 51px;
  margin-top: 3px;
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

.register-submit:hover,
.register-submit:focus-visible {
  background: linear-gradient(135deg, #0b665f 0%, #0f8d82 100%);
  box-shadow: 0 15px 32px rgba(13, 148, 136, 0.3);
  transform: translateY(-1px);
}

.register-submit.is-loading {
  transform: none;
}

.register-submit span {
  margin-right: 8px;
}

.register-submit .el-icon {
  transition: transform 0.2s ease;
}

.register-submit:hover .el-icon {
  transform: translateX(3px);
}

.register-switch {
  margin: 16px 0 0;
  color: #6a7b8f;
  font-size: 13px;
  text-align: center;
}

.register-switch__link {
  color: #0f766e;
  font-weight: 650;
  border-radius: 4px;
  transition: color 0.2s ease;
}

.register-switch__link:hover,
.register-switch__link:focus-visible {
  color: #0b5d57;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.register-hint {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  padding: 12px 14px;
  margin-top: 18px;
  color: #687b8f;
  background: #f5f8fa;
  border: 1px solid #edf1f4;
  border-radius: 12px;
}

.register-hint .el-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  color: #7d9b9b;
}

.register-hint p {
  margin: 0;
  font-size: 12px;
  line-height: 1.7;
}

.register-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 18px;
  margin-top: 20px;
  color: #9ba8b7;
  font-size: 10.5px;
  letter-spacing: 0.045em;
  border-top: 1px solid #edf1f4;
}

.register-panel__caption {
  position: relative;
  z-index: 1;
  margin: 20px 0 0;
  color: #8c9dab;
  font-size: 11.5px;
  letter-spacing: 0.04em;
}

@media (max-width: 1060px) {
  .register-page {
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
  .register-page {
    display: flex;
    min-height: 100vh;
  }

  .showcase {
    display: none;
  }

  .register-panel {
    flex: 1;
    justify-content: center;
    width: 100%;
    min-height: 100vh;
    padding: 28px 20px 22px;
  }
}

@media (max-width: 460px) {
  .register-card {
    padding: 26px 22px;
    border-radius: 23px;
  }

  .register-card__meta {
    margin-bottom: 22px;
  }

  .field-label__hint {
    font-size: 11px;
  }

  .register-card__footer {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
