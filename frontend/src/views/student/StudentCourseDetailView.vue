<script setup lang="ts">
import { computed, ref, watch, type CSSProperties } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  Check,
  CircleCheck,
  Clock,
  Collection,
  Lock,
  Plus,
  Reading,
  Refresh,
} from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { createEnrollmentApi, getCourseApi } from '@/api/course'
import type {
  CourseChapter,
  CourseDetail,
  CourseSummary,
  EnrollmentData,
  TeachingTeamMember,
  TeachingTeamRole,
} from '@/types/course'
import { getErrorMessage } from '@/utils/request'
import {
  courseStatusLabel,
  courseStatusTagType,
  findMyEnrollment,
  findPublishedCourse,
  formatDateTime,
  isConflictError,
  isNotFoundError,
  parseCourseId,
  teachingRoleLabel,
  teachingRoleTagType,
} from '@/utils/studentCourse'

type DetailState = 'idle' | 'enrolled' | 'preview' | 'notFound' | 'error'

interface ChapterItem extends CourseChapter {
  order: number
  depth: number
  childrenCount: number
}

const route = useRoute()
const router = useRouter()

const courseId = computed<number | null>(() => parseCourseId(route.params.courseId))
const invalidId = computed(() => courseId.value === null)

const state = ref<DetailState>('idle')
const loading = ref(false)
const errorMessage = ref('')
const detail = ref<CourseDetail | null>(null)
const courseSummary = ref<CourseSummary | null>(null)
const enrollment = ref<EnrollmentData | null>(null)
const enrolling = ref(false)

let loadRequestId = 0

const course = computed<CourseSummary | CourseDetail | null>(
  () => detail.value ?? courseSummary.value,
)
const detailUnavailable = computed(
  () => state.value === 'enrolled' && detail.value === null,
)

/** 后端按树形顺序返回扁平章节列表（父章节在子章节之前），这里换算缩进层级与子章节数。 */
const chapterItems = computed<ChapterItem[]>(() => {
  const chapters = detail.value?.chapters ?? []
  if (chapters.length === 0) return []
  const ids = new Set(chapters.map((chapter) => chapter.id))
  const depthById = new Map<number, number>()
  const childrenCount = new Map<number, number>()
  for (const chapter of chapters) {
    const parentId = chapter.parentId
    const hasKnownParent = parentId !== null && ids.has(parentId)
    depthById.set(
      chapter.id,
      hasKnownParent ? (depthById.get(parentId as number) ?? 0) + 1 : 0,
    )
    if (hasKnownParent) {
      childrenCount.set(parentId as number, (childrenCount.get(parentId as number) ?? 0) + 1)
    }
  }
  return chapters.map((chapter, index) => ({
    ...chapter,
    order: index + 1,
    depth: Math.min(depthById.get(chapter.id) ?? 0, 4),
    childrenCount: childrenCount.get(chapter.id) ?? 0,
  }))
})

function clearContent(): void {
  detail.value = null
  courseSummary.value = null
  enrollment.value = null
}

function chapterStyle(depth: number): CSSProperties {
  return { '--chapter-depth': String(Math.max(0, Math.min(depth, 4))) } as CSSProperties
}

function memberName(member: TeachingTeamMember): string {
  return member.displayName?.trim() || member.username || '教师'
}

function memberInitial(member: TeachingTeamMember): string {
  return memberName(member).slice(0, 1).toUpperCase()
}

function memberTone(role: TeachingTeamRole): string {
  switch (role) {
    case 'LEAD_TEACHER':
      return 'lead'
    case 'TEACHER':
      return 'teacher'
    case 'ASSISTANT':
      return 'assistant'
    default:
      return 'assistant'
  }
}

async function loadEnrollmentRecord(id: number): Promise<void> {
  try {
    const record = await findMyEnrollment(id)
    if (courseId.value === id && state.value === 'enrolled') {
      enrollment.value = record
    }
  } catch {
    // 选课时间仅用于展示，加载失败不影响已选状态与课程内容。
  }
}

async function loadDetail(): Promise<void> {
  const requestId = ++loadRequestId
  errorMessage.value = ''
  const id = courseId.value
  if (id === null) {
    clearContent()
    state.value = 'idle'
    loading.value = false
    return
  }
  loading.value = true
  try {
    // 1. 已选学员可以直接读取详情（后端校验课程已发布且本人已选课）。
    let visibleDetail: CourseDetail | null = null
    try {
      visibleDetail = await getCourseApi(id)
    } catch (err) {
      if (!isNotFoundError(err)) throw err
    }
    if (requestId !== loadRequestId) return

    if (visibleDetail) {
      detail.value = visibleDetail
      courseSummary.value = null
      enrollment.value = null
      state.value = 'enrolled'
      void loadEnrollmentRecord(id)
      return
    }

    // 2. 详情不可见：可能是尚未选课，也可能是已选课但课程已下架/归档。
    //    通过选课列表与已发布课程列表区分，并尽量给出可读的课程摘要。
    const [record, summary] = await Promise.all([
      findMyEnrollment(id),
      findPublishedCourse(id).catch(() => null),
    ])
    if (requestId !== loadRequestId) return

    if (record) {
      detail.value = null
      enrollment.value = record
      courseSummary.value = summary ?? record.course
      state.value = 'enrolled'
      return
    }
    if (summary) {
      detail.value = null
      enrollment.value = null
      courseSummary.value = summary
      state.value = 'preview'
      return
    }

    clearContent()
    state.value = 'notFound'
    errorMessage.value = '课程不存在、尚未发布，或当前账号暂无法查看。若你刚刚完成选课，可稍后重试。'
  } catch (err) {
    if (requestId !== loadRequestId) return
    clearContent()
    state.value = 'error'
    errorMessage.value = getErrorMessage(err, '无法加载课程详情，请稍后重试')
  } finally {
    if (requestId === loadRequestId) loading.value = false
  }
}

async function handleEnroll(): Promise<void> {
  const id = courseId.value
  if (id === null || enrolling.value || state.value !== 'preview') return
  enrolling.value = true
  try {
    await createEnrollmentApi(id)
    ElMessage.success('选课成功，正在为你打开完整课程内容')
    await loadDetail()
  } catch (err) {
    if (isConflictError(err)) {
      // 重复选课：给出后端可读提示，并刷新为“已选”状态，避免再次提交。
      ElMessage.warning(getErrorMessage(err, '已选择该课程，请勿重复选课'))
      await loadDetail()
    } else {
      ElMessage.error(getErrorMessage(err, '选课失败，请稍后重试'))
    }
  } finally {
    enrolling.value = false
  }
}

function backToCourses(): void {
  void router.push({ name: 'student-courses' })
}

function retry(): void {
  void loadDetail()
}

watch(
  () => route.params.courseId,
  () => {
    void loadDetail()
  },
  { immediate: true },
)
</script>

<template>
  <ExamShell
    role-label="学员"
    title="课程详情"
    subtitle="查看课程介绍、章节内容与教学团队；未选课时可先了解课程摘要并完成选课。"
    back-to="/student/courses"
    back-label="返回课程中心"
    eyebrow="SPM · 课程详情"
    :icon="Reading"
  >
    <div v-if="invalidId" class="exam-panel detail-result">
      <el-result
        icon="warning"
        title="课程编号无效"
        sub-title="地址中的课程编号格式不正确，请从课程中心重新选择课程。"
      >
        <template #extra>
          <el-button type="primary" :icon="Collection" @click="backToCourses">
            返回课程中心
          </el-button>
        </template>
      </el-result>
    </div>

    <div
      v-else
      v-loading="loading"
      class="detail-body"
      element-loading-text="正在加载课程详情..."
    >
      <div v-if="state === 'error' || state === 'notFound'" class="exam-panel detail-result">
        <el-result
          :icon="state === 'notFound' ? 'warning' : 'error'"
          :title="state === 'notFound' ? '课程不可见' : '课程加载失败'"
          :sub-title="errorMessage"
        >
          <template #extra>
            <el-button type="primary" :icon="Refresh" @click="retry">重新加载</el-button>
            <el-button :icon="Collection" @click="backToCourses">返回课程中心</el-button>
          </template>
        </el-result>
      </div>

      <template v-else-if="course">
        <section class="exam-panel detail-hero">
          <div class="detail-hero__main">
            <div class="detail-hero__tags">
              <span class="detail-code">{{ course.courseCode }}</span>
              <el-tag :type="courseStatusTagType(course.status)" effect="plain">
                {{ courseStatusLabel(course.status) }}
              </el-tag>
              <el-tag v-if="state === 'enrolled'" type="success" effect="plain" round>
                已选
              </el-tag>
              <el-tag v-else type="info" effect="plain" round>未选课</el-tag>
            </div>
            <h2 class="detail-title">{{ course.title }}</h2>
            <p class="detail-summary">{{ course.summary || '教师暂未填写课程简介。' }}</p>
            <div class="detail-meta">
              <span>
                <el-icon><Clock /></el-icon>
                最近更新：{{ formatDateTime(course.updatedAt) }}
              </span>
              <span v-if="state === 'enrolled' && enrollment">
                <el-icon><CircleCheck /></el-icon>
                选课时间：{{ formatDateTime(enrollment.enrolledAt) }}
              </span>
            </div>
          </div>
          <div class="detail-hero__action">
            <template v-if="state === 'preview'">
              <el-button
                type="primary"
                size="large"
                :icon="Plus"
                :loading="enrolling"
                @click="handleEnroll"
              >
                {{ enrolling ? '正在选课...' : '选课' }}
              </el-button>
              <span class="detail-hero__hint">选课成功后即可查看完整课程内容</span>
            </template>
            <template v-else>
              <el-button type="success" size="large" plain disabled :icon="Check">
                已选
              </el-button>
              <router-link
                :to="{ name: 'student-courses', query: { tab: 'mine' } }"
                class="detail-mine-link"
              >
                查看我的选课
              </router-link>
            </template>
          </div>
        </section>

        <el-alert
          v-if="state === 'preview'"
          class="detail-notice"
          type="info"
          :closable="false"
          show-icon
          title="当前未选课，仅展示课程公开摘要"
        >
          按课程访问权限，完整的课程介绍、章节内容与教学团队在选课后开放。确认要学习这门课程时，点击上方“选课”即可加入。
        </el-alert>
        <el-alert
          v-else-if="detailUnavailable"
          class="detail-notice"
          type="warning"
          :closable="false"
          show-icon
          title="课程详情暂不可见"
        >
          你已选择该课程，但课程可能已归档或暂未开放，当前仅展示选课记录中的课程摘要。
        </el-alert>

        <template v-if="detail">
          <section class="exam-panel detail-section">
            <div class="exam-panel__head">
              <div>
                <h2>课程介绍</h2>
                <span class="exam-muted">课程目标、内容范围与学习建议</span>
              </div>
            </div>
            <p v-if="detail.description" class="detail-description">{{ detail.description }}</p>
            <p v-else class="detail-description detail-placeholder">教师暂未填写课程介绍。</p>
          </section>

          <section class="exam-panel detail-section">
            <div class="exam-panel__head">
              <div>
                <h2>
                  章节内容
                  <span class="detail-count">{{ chapterItems.length }}</span>
                </h2>
                <span class="exam-muted">按章节顺序展示已发布的学习内容，子章节缩进显示</span>
              </div>
            </div>
            <div v-if="chapterItems.length > 0" class="chapter-list">
              <article
                v-for="item in chapterItems"
                :key="item.id"
                class="chapter-card"
                :class="{ 'chapter-card--nested': item.depth > 0 }"
                :style="chapterStyle(item.depth)"
              >
                <header class="chapter-card__head">
                  <span class="chapter-card__index">{{ String(item.order).padStart(2, '0') }}</span>
                  <h3>{{ item.title }}</h3>
                  <el-tag v-if="item.depth > 0" size="small" type="info" effect="plain" round>
                    子章节
                  </el-tag>
                  <span v-if="item.childrenCount > 0" class="chapter-card__children">
                    含 {{ item.childrenCount }} 个子章节
                  </span>
                </header>
                <p v-if="item.content" class="chapter-card__content">{{ item.content }}</p>
                <p v-else class="chapter-card__content chapter-card__content--empty">
                  本章节暂未填写学习内容。
                </p>
              </article>
            </div>
            <div v-else class="exam-empty">
              <p>教师尚未发布章节内容，请稍后再来查看。</p>
            </div>
          </section>

          <section class="exam-panel detail-section">
            <div class="exam-panel__head">
              <div>
                <h2>
                  教学团队
                  <span class="detail-count">{{ detail.teachingTeam.length }}</span>
                </h2>
                <span class="exam-muted">课程负责人、授课教师与助教</span>
              </div>
            </div>
            <div v-if="detail.teachingTeam.length > 0" class="team-grid">
              <div
                v-for="member in detail.teachingTeam"
                :key="member.userId"
                class="team-card"
              >
                <div class="team-avatar" :class="`team-avatar--${memberTone(member.teamRole)}`">
                  {{ memberInitial(member) }}
                </div>
                <div class="team-info">
                  <strong class="team-name">{{ memberName(member) }}</strong>
                  <span class="team-username">@{{ member.username }}</span>
                </div>
                <el-tag
                  :type="teachingRoleTagType(member.teamRole)"
                  size="small"
                  effect="plain"
                >
                  {{ teachingRoleLabel(member.teamRole) }}
                </el-tag>
              </div>
            </div>
            <div v-else class="exam-empty">
              <p>教师暂未维护教学团队信息。</p>
            </div>
          </section>
        </template>

        <section v-if="state === 'preview'" class="exam-panel detail-section">
          <div class="exam-panel__head">
            <div>
              <h2>选课后可查看</h2>
              <span class="exam-muted">以下内容在选课后完整开放</span>
            </div>
          </div>
          <div class="locked-grid">
            <div class="locked-item">
              <span class="locked-item__icon"><el-icon><Lock /></el-icon></span>
              <div>
                <strong>课程介绍</strong>
                <span>课程目标、内容范围与学习建议</span>
              </div>
            </div>
            <div class="locked-item">
              <span class="locked-item__icon"><el-icon><Lock /></el-icon></span>
              <div>
                <strong>章节内容</strong>
                <span>已发布章节的标题与学习内容</span>
              </div>
            </div>
            <div class="locked-item">
              <span class="locked-item__icon"><el-icon><Lock /></el-icon></span>
              <div>
                <strong>教学团队</strong>
                <span>课程负责人、授课教师与助教</span>
              </div>
            </div>
          </div>
        </section>
      </template>
    </div>
  </ExamShell>
</template>

<style scoped>
.detail-body {
  min-height: 240px;
}

.detail-result {
  padding: 8px 0;
}

.detail-hero {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 24px;
}

.detail-hero__main {
  flex: 1;
  min-width: 0;
}

.detail-hero__tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.detail-code {
  display: inline-block;
  padding: 3px 10px;
  color: #0f766e;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.04em;
  word-break: break-all;
  background: #eef8f7;
  border: 1px solid #cfeae7;
  border-radius: 6px;
}

.detail-title {
  margin: 0 0 10px;
  color: #16253b;
  font-size: 24px;
  line-height: 1.4;
  word-break: break-word;
}

.detail-summary {
  margin: 0 0 14px;
  color: #4d6076;
  font-size: 14px;
  line-height: 1.8;
  word-break: break-word;
}

.detail-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 22px;
  color: #7a8999;
  font-size: 12.5px;
}

.detail-meta span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.detail-hero__action {
  display: flex;
  flex: none;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  width: 190px;
  padding-top: 6px;
}

.detail-hero__action :deep(.el-button) {
  width: 100%;
  margin-left: 0;
}

.detail-hero__hint {
  color: #7a8999;
  font-size: 12px;
  line-height: 1.5;
  text-align: center;
}

.detail-mine-link {
  color: #0f766e;
  font-size: 13px;
  font-weight: 600;
  text-decoration: none;
}

.detail-mine-link:hover {
  text-decoration: underline;
}

.detail-notice {
  margin-bottom: 16px;
  border-radius: 10px;
}

.detail-section {
  margin-top: 16px;
}

.detail-count {
  display: inline-grid;
  place-items: center;
  min-width: 22px;
  height: 20px;
  padding: 0 7px;
  margin-left: 2px;
  color: #0f766e;
  font-size: 12px;
  font-weight: 700;
  vertical-align: middle;
  background: #e6f7f5;
  border-radius: 999px;
}

.detail-description {
  margin: 0;
  color: #33475e;
  font-size: 14px;
  line-height: 1.9;
  word-break: break-word;
  white-space: pre-wrap;
}

.detail-placeholder {
  color: #8997a6;
}

.chapter-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.chapter-card {
  padding: 14px 16px;
  margin-left: calc(var(--chapter-depth, 0) * 22px);
  background: #fbfcfd;
  border: 1px solid #e2e9f0;
  border-radius: 10px;
}

.chapter-card--nested {
  background: #f7fafc;
  border-left: 3px solid #9ad9d2;
}

.chapter-card__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.chapter-card__index {
  display: inline-grid;
  flex: none;
  place-items: center;
  min-width: 30px;
  height: 24px;
  padding: 0 6px;
  color: #0f766e;
  font-size: 12px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  background: #e6f7f5;
  border-radius: 6px;
}

.chapter-card__head h3 {
  flex: 1;
  min-width: 140px;
  margin: 0;
  color: #16253b;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.5;
  word-break: break-word;
}

.chapter-card__children {
  color: #7a8999;
  font-size: 12px;
  white-space: nowrap;
}

.chapter-card__content {
  margin: 10px 0 0;
  color: #33475e;
  font-size: 13.5px;
  line-height: 1.9;
  word-break: break-word;
  white-space: pre-wrap;
}

.chapter-card__content--empty {
  color: #8997a6;
}

.team-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(250px, 1fr));
  gap: 12px;
}

.team-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  background: #fbfcfd;
  border: 1px solid #e2e9f0;
  border-radius: 10px;
}

.team-avatar {
  display: inline-grid;
  flex: none;
  place-items: center;
  width: 42px;
  height: 42px;
  color: #fff;
  font-size: 16px;
  font-weight: 700;
  border-radius: 50%;
}

.team-avatar--lead {
  background: linear-gradient(135deg, #d97706, #f59e0b);
}

.team-avatar--teacher {
  background: linear-gradient(135deg, #0f766e, #14b8a6);
}

.team-avatar--assistant {
  background: linear-gradient(135deg, #475569, #64748b);
}

.team-info {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.team-name {
  overflow: hidden;
  color: #16253b;
  font-size: 14px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.team-username {
  overflow: hidden;
  color: #7a8999;
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.team-card :deep(.el-tag) {
  flex: none;
}

.locked-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 12px;
}

.locked-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  background: #fbfcfd;
  border: 1px dashed #d5dee7;
  border-radius: 10px;
}

.locked-item__icon {
  display: inline-grid;
  flex: none;
  place-items: center;
  width: 36px;
  height: 36px;
  color: #5f7184;
  background: #eef2f6;
  border-radius: 9px;
}

.locked-item div {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.locked-item strong {
  color: #16253b;
  font-size: 14px;
  font-weight: 600;
}

.locked-item span {
  color: #7a8999;
  font-size: 12px;
  line-height: 1.5;
}

@media (max-width: 720px) {
  .detail-hero {
    flex-direction: column;
    gap: 16px;
  }

  .detail-hero__action {
    align-items: flex-start;
    width: 100%;
  }

  .detail-hero__action :deep(.el-button) {
    width: auto;
  }

  .chapter-card {
    margin-left: 0;
  }
}
</style>
