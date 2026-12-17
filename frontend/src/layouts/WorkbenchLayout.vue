<script setup lang="ts">
import { computed, markRaw, onMounted, ref, type Component } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  CircleCheck,
  Clock,
  DataBoard,
  EditPen,
  Lock,
  Reading,
  Setting,
  SwitchButton,
  UserFilled,
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import type { RoleCode } from '@/types/auth'
import { getErrorMessage } from '@/utils/request'

interface WorkbenchConfig {
  roleLabel: string
  eyebrow: string
  headline: string
  summary: string
  icon: Component
  nextSteps: string[]
}

const props = defineProps<{
  roleCode: RoleCode
}>()

const roleConfigs: Record<RoleCode, WorkbenchConfig> = {
  STUDENT: {
    roleLabel: '学员',
    eyebrow: 'STUDENT WORKSPACE',
    headline: '学员工作台',
    summary: '从这里走进课程、完成在线小测验，并在教师确认发布后查看自己的小测成绩。',
    icon: markRaw(Reading),
    nextSteps: [
      '浏览已发布课程，了解课程介绍、章节内容与教学团队',
      '选课并进入课程学习空间',
      '参加在线小测验，查询教师确认发布后的小测成绩',
    ],
  },
  TEACHER: {
    roleLabel: '教师',
    eyebrow: 'TEACHER WORKSPACE',
    headline: '教师工作台',
    summary: '围绕所授课程维护教学内容与题库，按比例组卷，批改简答题并确认发布小测成绩。',
    icon: markRaw(EditPen),
    nextSteps: [
      '编辑课程介绍、章节内容与教学团队',
      '维护题库、按模板批量导入，并按比例约束组卷',
      '批改简答题，确认发布在线小测成绩',
    ],
  },
  ADMIN: {
    roleLabel: '管理员',
    eyebrow: 'ADMIN WORKSPACE',
    headline: '管理员工作台',
    summary: '维护平台账号、角色与基础数据，为课程教学与在线测验提供可靠的权限底座。',
    icon: markRaw(Setting),
    nextSteps: [
      '维护用户账号与角色分配',
      '维护课程与基础数据字典',
      '按确认范围查看审计与运行信息',
    ],
  },
}

const roleLabels: Record<RoleCode, string> = {
  STUDENT: '学员',
  TEACHER: '教师',
  ADMIN: '管理员',
}

const router = useRouter()
const auth = useAuthStore()
const profileError = ref('')

const config = computed(() => roleConfigs[props.roleCode])
const toneClass = computed(() => `workbench--${props.roleCode.toLowerCase()}`)
const roleDisplay = computed(() =>
  auth.roles.map((role) => `${roleLabels[role] ?? role} ${role}`).join('、'),
)
const avatarText = computed(() => {
  const name = auth.user?.displayName?.trim() || auth.user?.username || 'SPM'
  return name.slice(0, 1).toUpperCase()
})

async function refreshProfile(): Promise<void> {
  profileError.value = ''
  try {
    const currentUser = await auth.fetchCurrentUser()
    if (!currentUser) {
      await router.replace({ name: 'login', query: { expired: '1' } })
    }
  } catch (error) {
    profileError.value = getErrorMessage(error, '无法获取当前用户信息，请确认后端服务已启动')
  }
}

async function handleLogout(): Promise<void> {
  auth.logout()
  await router.replace({ name: 'login' })
  ElMessage.success('已安全退出登录')
}

onMounted(() => {
  void refreshProfile()
})
</script>

<template>
  <div class="workbench" :class="toneClass">
    <div class="workbench__noise" aria-hidden="true"></div>

    <header class="topbar">
      <router-link to="/" class="brand" aria-label="返回 SPM 平台入口">
        <span class="brand__mark" aria-hidden="true">S</span>
        <span class="brand__text">
          <strong>SPM</strong>
          <small>在线学习平台</small>
        </span>
      </router-link>

      <div class="topbar__account">
        <div v-if="auth.user" class="user-chip">
          <span class="avatar" aria-hidden="true">{{ avatarText }}</span>
          <span class="user-chip__meta">
            <strong>{{ auth.user.displayName }}</strong>
            <small>{{ auth.user.username }} · {{ config.roleLabel }}端</small>
          </span>
        </div>
        <span v-else class="user-chip user-chip--loading">正在同步账号信息…</span>
        <el-button class="logout-button" :icon="SwitchButton" plain @click="handleLogout">
          退出登录
        </el-button>
      </div>
    </header>

    <main class="workbench__main">
      <section class="hero">
        <div class="hero__copy">
          <p class="hero__eyebrow">
            <span class="hero__eyebrow-line" aria-hidden="true"></span>
            {{ config.eyebrow }}
          </p>
          <h1>{{ config.headline }}</h1>
          <p class="hero__summary">{{ config.summary }}</p>
          <p class="hero__verified">
            <span class="hero__pulse" aria-hidden="true"></span>
            当前身份已通过 <code>GET /api/v1/auth/me</code> 校验
          </p>
        </div>

        <div class="hero__emblem" aria-hidden="true">
          <span class="emblem-ring emblem-ring--outer"></span>
          <span class="emblem-ring emblem-ring--inner"></span>
          <div class="emblem-core">
            <el-icon :size="39"><component :is="config.icon" /></el-icon>
            <span>{{ config.roleLabel }}端</span>
          </div>
        </div>
      </section>

      <el-alert
        v-if="profileError"
        class="profile-alert"
        :title="profileError"
        type="error"
        :closable="false"
        show-icon
      >
        <template #default>
          <button type="button" class="text-action" @click="refreshProfile">重新获取身份信息</button>
        </template>
      </el-alert>

      <section class="workspace-grid">
        <article class="panel identity-card">
          <header class="panel__header">
            <div>
              <p class="panel__kicker">CURRENT IDENTITY</p>
              <h2>当前登录身份</h2>
            </div>
            <span class="role-pill">
              {{ config.roleLabel }}端
              <code>{{ roleCode }}</code>
            </span>
          </header>

          <div v-if="!auth.user && auth.loadingProfile" class="identity-skeleton" aria-label="正在加载身份信息">
            <el-skeleton :rows="4" animated />
          </div>

          <dl v-else-if="auth.user" class="identity-list">
            <div class="identity-item">
              <dt>用户名</dt>
              <dd>{{ auth.user.username }}</dd>
            </div>
            <div class="identity-item">
              <dt>展示名称</dt>
              <dd>{{ auth.user.displayName }}</dd>
            </div>
            <div class="identity-item">
              <dt>角色</dt>
              <dd class="identity-roles">
                <span v-for="role in auth.user.roles" :key="role" class="role-chip">
                  {{ roleLabels[role] ?? role }}
                  <code>{{ role }}</code>
                </span>
              </dd>
            </div>
            <div class="identity-item">
              <dt>用户编号</dt>
              <dd><code class="id-code">#{{ auth.user.id }}</code></dd>
            </div>
          </dl>

          <div v-else class="identity-empty">
            <p>尚未获取到当前用户信息。</p>
            <el-button size="small" @click="refreshProfile">重新获取</el-button>
          </div>

          <p class="identity-note">
            <el-icon :size="16"><CircleCheck /></el-icon>
            <span>用户名、展示名称与角色均来自后端数据库实时返回，不使用前端假数据。</span>
          </p>
        </article>

        <article class="panel next-card">
          <header class="panel__header">
            <div>
              <p class="panel__kicker">ROADMAP · NOT YET AVAILABLE</p>
              <h2>后续业务能力</h2>
            </div>
            <span class="phase-tag">M1 待实现</span>
          </header>

          <div class="pending-banner">
            <el-icon :size="18"><Clock /></el-icon>
            <p>当前为 D1—D3 可运行骨架。以下能力尚未开放，本页不会展示模拟业务数据。</p>
          </div>

          <ol class="next-steps">
            <li v-for="(step, index) in config.nextSteps" :key="step">
              <span class="next-steps__index">{{ String(index + 1).padStart(2, '0') }}</span>
              <span class="next-steps__text">{{ step }}</span>
              <span class="next-steps__state">待实现</span>
            </li>
          </ol>
        </article>
      </section>

      <section class="foundation-strip" aria-label="当前已交付的基础能力">
        <div class="foundation-item">
          <span class="foundation-item__icon"><el-icon :size="19"><Lock /></el-icon></span>
          <div>
            <strong>认证与权限已接通</strong>
            <p>JWT 无状态登录 · BCrypt 哈希 · 方法级 RBAC</p>
          </div>
        </div>
        <div class="foundation-item">
          <span class="foundation-item__icon"><el-icon :size="19"><DataBoard /></el-icon></span>
          <div>
            <strong>数据基线已就绪</strong>
            <p>H2 嵌入式文件库 · Flyway 自动迁移</p>
          </div>
        </div>
        <div class="foundation-item">
          <span class="foundation-item__icon"><el-icon :size="19"><UserFilled /></el-icon></span>
          <div>
            <strong>角色入口已生效</strong>
            <p>路由守卫拦截越权访问 · 退出清除登录态</p>
          </div>
        </div>
      </section>
    </main>

    <footer class="workbench__footer">
      <span>SPM-8 · 软件项目管理在线学习平台</span>
      <span>D1—D3 技术奠基 · 当前登录角色：{{ roleDisplay || config.roleLabel }}</span>
    </footer>
  </div>
</template>

<style scoped>
.workbench {
  --role-accent: #5eead4;
  --role-accent-strong: #0f766e;
  --role-soft: #e7f8f5;
  --role-border: #c7ece6;
  --hero-bg:
    radial-gradient(circle at 84% 15%, rgba(94, 234, 212, 0.22), transparent 25%),
    linear-gradient(125deg, #081f33 0%, #0b3f4a 100%);
  --avatar-bg: linear-gradient(145deg, #0f766e, #2dd4bf);
  --avatar-ink: #ffffff;

  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  overflow: hidden;
  background:
    radial-gradient(circle at 6% 0%, var(--role-soft), transparent 28%),
    #f2f5f8;
}

.workbench--teacher {
  --role-accent: #bfdbfe;
  --role-accent-strong: #1d4ed8;
  --role-soft: #edf3ff;
  --role-border: #d2e1fa;
  --hero-bg:
    radial-gradient(circle at 84% 15%, rgba(147, 197, 253, 0.3), transparent 25%),
    linear-gradient(125deg, #121f3d 0%, #1e3a8a 100%);
  --avatar-bg: linear-gradient(145deg, #1d4ed8, #60a5fa);
  --avatar-ink: #ffffff;
}

.workbench--admin {
  --role-accent: #fde68a;
  --role-accent-strong: #9a5b13;
  --role-soft: #fff6e5;
  --role-border: #f3dfb7;
  --hero-bg:
    radial-gradient(circle at 84% 15%, rgba(253, 230, 138, 0.25), transparent 25%),
    linear-gradient(125deg, #19202f 0%, #5a4025 100%);
  --avatar-bg: linear-gradient(145deg, #92400e, #f59e0b);
  --avatar-ink: #fffbeb;
}

.workbench__noise {
  position: absolute;
  top: -240px;
  left: 42%;
  width: 560px;
  height: 560px;
  background: radial-gradient(circle, var(--role-soft), transparent 68%);
  pointer-events: none;
  opacity: 0.75;
}

.topbar {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  width: min(1200px, calc(100% - 64px));
  margin: 0 auto;
  padding: 25px 0 21px;
}

.brand {
  display: inline-flex;
  align-items: center;
  gap: 11px;
  border-radius: 12px;
}

.brand__mark {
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

.brand__text {
  display: flex;
  flex-direction: column;
  line-height: 1.1;
}

.brand__text strong {
  color: #10233f;
  font-size: 17px;
  font-weight: 800;
  letter-spacing: 0.13em;
}

.brand__text small {
  margin-top: 4px;
  color: #8190a1;
  font-size: 10.5px;
  letter-spacing: 0.08em;
}

.topbar__account {
  display: flex;
  align-items: center;
  gap: 13px;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 6px 14px 6px 6px;
  background: rgba(255, 255, 255, 0.78);
  border: 1px solid rgba(222, 231, 237, 0.9);
  border-radius: 16px;
  box-shadow: 0 5px 18px rgba(16, 35, 63, 0.045);
  backdrop-filter: blur(12px);
}

.user-chip--loading {
  padding: 13px 16px;
  color: #77889a;
  font-size: 12px;
}

.avatar {
  display: grid;
  flex: 0 0 auto;
  place-items: center;
  width: 38px;
  height: 38px;
  color: var(--avatar-ink);
  font-size: 15px;
  font-weight: 750;
  background: var(--avatar-bg);
  border-radius: 12px;
  box-shadow: 0 5px 13px rgba(20, 45, 70, 0.14);
}

.user-chip__meta {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.25;
}

.user-chip__meta strong {
  max-width: 170px;
  overflow: hidden;
  color: #182c45;
  font-size: 13px;
  font-weight: 700;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-chip__meta small {
  margin-top: 3px;
  color: #7c8c9e;
  font-size: 11px;
  white-space: nowrap;
}

.logout-button {
  height: 40px;
  padding: 0 15px;
  color: #4b6178;
  font-size: 13px;
  font-weight: 600;
  background: rgba(255, 255, 255, 0.78);
  border-color: #dfe7ee;
  border-radius: 12px;
  transition:
    color 0.2s ease,
    background-color 0.2s ease,
    border-color 0.2s ease;
}

.logout-button:hover {
  color: #a63b3b;
  background: #fff8f7;
  border-color: #f1cccc;
}

.workbench__main {
  position: relative;
  z-index: 1;
  flex: 1;
  width: min(1200px, calc(100% - 64px));
  margin: 0 auto;
  padding-bottom: 34px;
}

.hero {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 30px;
  min-height: 264px;
  padding: 42px 48px;
  overflow: hidden;
  color: #ffffff;
  background: var(--hero-bg);
  border-radius: 27px;
  box-shadow: 0 22px 48px rgba(16, 35, 63, 0.16);
}

.hero::before {
  position: absolute;
  top: -112px;
  right: 52px;
  width: 290px;
  height: 290px;
  content: "";
  border: 1px solid rgba(255, 255, 255, 0.11);
  border-radius: 50%;
}

.hero::after {
  position: absolute;
  right: 24%;
  bottom: -86px;
  width: 190px;
  height: 190px;
  content: "";
  background: repeating-linear-gradient(
    45deg,
    rgba(255, 255, 255, 0.035) 0,
    rgba(255, 255, 255, 0.035) 1px,
    transparent 1px,
    transparent 8px
  );
  border-radius: 50%;
}

.hero__copy {
  position: relative;
  z-index: 1;
  width: min(690px, 82%);
}

.hero__eyebrow {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0 0 14px;
  color: var(--role-accent);
  font-size: 10.5px;
  font-weight: 750;
  letter-spacing: 0.19em;
}

.hero__eyebrow-line {
  width: 23px;
  height: 1.5px;
  background: var(--role-accent);
  border-radius: 3px;
}

.hero h1 {
  margin: 0;
  font-size: clamp(31px, 3.35vw, 45px);
  font-weight: 760;
  line-height: 1.25;
  letter-spacing: -0.035em;
}

.hero__summary {
  max-width: 610px;
  margin: 14px 0 0;
  color: rgba(239, 249, 252, 0.73);
  font-size: 14px;
  line-height: 1.8;
}

.hero__verified {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  padding: 7px 12px;
  margin: 22px 0 0;
  color: rgba(238, 251, 249, 0.77);
  font-size: 11.5px;
  background: rgba(255, 255, 255, 0.075);
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-radius: 999px;
}

.hero__verified code {
  color: #ffffff;
  font-size: 11px;
  letter-spacing: 0.015em;
}

.hero__pulse {
  width: 6px;
  height: 6px;
  background: var(--role-accent);
  border-radius: 50%;
  box-shadow: 0 0 0 4px color-mix(in srgb, var(--role-accent) 18%, transparent);
}

.hero__emblem {
  position: relative;
  z-index: 1;
  display: grid;
  flex: 0 0 auto;
  place-items: center;
  width: 170px;
  height: 170px;
}

.emblem-ring {
  position: absolute;
  border-radius: 50%;
}

.emblem-ring--outer {
  inset: 0;
  border: 1px solid rgba(255, 255, 255, 0.11);
  box-shadow: inset 0 0 0 14px rgba(255, 255, 255, 0.025);
}

.emblem-ring--inner {
  inset: 20px;
  border: 1px dashed rgba(255, 255, 255, 0.24);
  animation: emblem-rotate 32s linear infinite;
}

.emblem-core {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 99px;
  height: 99px;
  color: var(--role-accent);
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 31px;
  box-shadow:
    0 18px 35px rgba(0, 0, 0, 0.14),
    inset 0 1px 0 rgba(255, 255, 255, 0.14);
  backdrop-filter: blur(7px);
  transform: rotate(-4deg);
}

.emblem-core span {
  color: rgba(239, 249, 252, 0.77);
  font-size: 11px;
  letter-spacing: 0.09em;
  transform: rotate(4deg);
}

.profile-alert {
  margin-top: 20px;
  border-radius: 13px;
}

.text-action {
  padding: 0;
  margin-top: 5px;
  color: #657b91;
  font-size: 12px;
  text-decoration: underline;
  cursor: pointer;
  background: transparent;
  border: 0;
}

.workspace-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.04fr) minmax(0, 0.96fr);
  gap: 22px;
  margin-top: 22px;
}

.panel {
  padding: 28px 29px 25px;
  background: #ffffff;
  border: 1px solid rgba(223, 232, 238, 0.9);
  border-radius: 23px;
  box-shadow:
    0 12px 32px rgba(16, 35, 63, 0.045),
    0 1px 2px rgba(16, 35, 63, 0.02);
}

.panel__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 23px;
}

.panel__kicker {
  margin: 0 0 7px;
  color: #8d9eaf;
  font-size: 9.5px;
  font-weight: 750;
  letter-spacing: 0.17em;
}

.panel__header h2 {
  margin: 0;
  color: #152b45;
  font-size: 20px;
  font-weight: 730;
  letter-spacing: -0.02em;
}

.role-pill,
.phase-tag {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  color: var(--role-accent-strong);
  font-size: 11px;
  font-weight: 650;
  background: var(--role-soft);
  border: 1px solid var(--role-border);
  border-radius: 999px;
}

.role-pill code {
  font-size: 10px;
  font-weight: 750;
  letter-spacing: 0.03em;
}

.phase-tag {
  color: #7b8795;
  background: #f5f7f9;
  border-color: #e9eef2;
}

.identity-list {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  padding: 0;
  margin: 0;
}

.identity-item {
  min-height: 84px;
  padding: 14px 16px;
  background: #f7f9fb;
  border: 1px solid #eff3f6;
  border-radius: 14px;
}

.identity-item dt {
  margin: 0 0 8px;
  color: #8797a7;
  font-size: 11px;
  font-weight: 550;
  letter-spacing: 0.035em;
}

.identity-item dd {
  margin: 0;
  overflow-wrap: anywhere;
  color: #213a54;
  font-size: 16px;
  font-weight: 680;
  line-height: 1.45;
}

.identity-roles {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.role-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 8px;
  color: var(--role-accent-strong);
  font-size: 12px;
  font-weight: 700;
  background: var(--role-soft);
  border: 1px solid var(--role-border);
  border-radius: 8px;
}

.role-chip code {
  font-size: 9.5px;
  letter-spacing: 0.03em;
}

.id-code {
  color: var(--role-accent-strong);
  font-size: 14px;
}

.identity-skeleton {
  min-height: 180px;
  padding: 8px 4px 0;
}

.identity-empty {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  min-height: 90px;
  padding: 14px 16px;
  color: #768899;
  font-size: 13px;
  background: #f7f9fb;
  border-radius: 14px;
}

.identity-empty p {
  margin: 0;
}

.identity-note {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 19px 0 0;
  color: #8090a0;
  font-size: 11.5px;
  line-height: 1.65;
}

.identity-note .el-icon {
  flex: 0 0 auto;
  margin-top: 1px;
  color: var(--role-accent-strong);
}

.pending-banner {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px 14px;
  color: #657587;
  background: #f7f9fb;
  border: 1px solid #eff3f6;
  border-radius: 13px;
}

.pending-banner .el-icon {
  flex: 0 0 auto;
  margin-top: 2px;
  color: #91a1b0;
}

.pending-banner p {
  margin: 0;
  font-size: 12px;
  line-height: 1.7;
}

.next-steps {
  padding: 0;
  margin: 17px 0 0;
  list-style: none;
}

.next-steps li {
  display: flex;
  align-items: center;
  gap: 13px;
  padding: 13px 2px;
  border-bottom: 1px solid #eff2f5;
}

.next-steps li:last-child {
  padding-bottom: 2px;
  border-bottom: 0;
}

.next-steps__index {
  flex: 0 0 auto;
  color: var(--role-accent-strong);
  font-family: "JetBrains Mono", "Cascadia Code", Consolas, monospace;
  font-size: 11px;
  font-weight: 750;
  letter-spacing: 0.02em;
}

.next-steps__text {
  flex: 1;
  color: #3b5067;
  font-size: 13px;
  line-height: 1.6;
}

.next-steps__state {
  flex: 0 0 auto;
  padding: 3px 7px;
  color: #91a0af;
  font-size: 10px;
  background: #f6f8fa;
  border-radius: 6px;
}

.foundation-strip {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 1px;
  margin-top: 22px;
  overflow: hidden;
  background: #e7edf2;
  border: 1px solid #e5ecf1;
  border-radius: 19px;
  box-shadow: 0 8px 25px rgba(16, 35, 63, 0.035);
}

.foundation-item {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  padding: 19px 21px;
  background: rgba(255, 255, 255, 0.83);
}

.foundation-item__icon {
  display: grid;
  flex: 0 0 auto;
  place-items: center;
  width: 38px;
  height: 38px;
  color: var(--role-accent-strong);
  background: var(--role-soft);
  border: 1px solid var(--role-border);
  border-radius: 12px;
}

.foundation-item strong {
  display: block;
  overflow: hidden;
  color: #2d435b;
  font-size: 12.5px;
  font-weight: 700;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.foundation-item p {
  margin: 5px 0 0;
  overflow: hidden;
  color: #8595a4;
  font-size: 10.5px;
  line-height: 1.5;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.workbench__footer {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  width: min(1200px, calc(100% - 64px));
  padding: 17px 0 22px;
  margin: 0 auto;
  color: #93a2b0;
  font-size: 10.5px;
  letter-spacing: 0.035em;
  border-top: 1px solid rgba(221, 230, 237, 0.75);
}

@keyframes emblem-rotate {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 980px) {
  .topbar,
  .workbench__main,
  .workbench__footer {
    width: min(1200px, calc(100% - 40px));
  }

  .hero {
    padding: 35px 34px;
  }

  .hero__copy {
    width: 78%;
  }

  .hero__emblem {
    width: 142px;
    height: 142px;
  }

  .workspace-grid {
    grid-template-columns: 1fr;
  }

  .foundation-strip {
    grid-template-columns: 1fr;
  }

  .foundation-item strong,
  .foundation-item p {
    white-space: normal;
  }
}

@media (max-width: 680px) {
  .topbar {
    align-items: flex-start;
    flex-wrap: wrap;
    gap: 14px;
    padding-top: 20px;
  }

  .topbar__account {
    justify-content: space-between;
    width: 100%;
  }

  .user-chip {
    min-width: 0;
  }

  .hero {
    min-height: auto;
    padding: 29px 25px;
    border-radius: 22px;
  }

  .hero__copy {
    width: 100%;
  }

  .hero__emblem {
    display: none;
  }

  .hero__verified {
    align-items: flex-start;
    flex-wrap: wrap;
    font-size: 10.5px;
    line-height: 1.7;
    border-radius: 15px;
  }

  .panel {
    padding: 23px 21px;
    border-radius: 20px;
  }

  .panel__header {
    align-items: flex-start;
    flex-wrap: wrap;
    margin-bottom: 19px;
  }

  .identity-list {
    grid-template-columns: 1fr;
  }

  .identity-item {
    min-height: 73px;
  }

  .next-steps li {
    align-items: flex-start;
  }

  .next-steps__state {
    margin-top: 3px;
  }

  .workbench__footer {
    flex-direction: column;
    align-items: flex-start;
    gap: 7px;
  }
}
</style>
