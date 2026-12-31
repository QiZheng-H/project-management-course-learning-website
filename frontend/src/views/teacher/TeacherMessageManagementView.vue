<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChatDotRound, Delete, Refresh } from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { getCourseApi, listCoursesApi } from '@/api/course'
import { deleteMessageApi, listMessagesApi } from '@/api/message'
import type {
  CourseDetail,
  CourseStatus,
  CourseSummary,
  TeachingTeamRole,
} from '@/types/course'
import type { MessageData } from '@/types/message'
import { useAuthStore } from '@/stores/auth'
import { getErrorMessage } from '@/utils/request'

const authStore = useAuthStore()

const courses = ref<CourseSummary[]>([])
const coursesLoading = ref(false)
const coursesError = ref('')
const selectedCourseId = ref<number | undefined>(undefined)

const courseDetail = ref<CourseDetail | null>(null)
const accessLoading = ref(false)
const accessError = ref('')

const messages = ref<MessageData[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const loading = ref(false)
const error = ref('')
const deletingId = ref<number | null>(null)

let coursesLoadSeq = 0
let accessLoadSeq = 0
let messagesLoadSeq = 0

const courseStatusLabels: Record<CourseStatus, string> = {
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  ARCHIVED: '已归档',
}
const teamRoleLabels: Record<TeachingTeamRole, string> = {
  LEAD_TEACHER: '课程负责人',
  TEACHER: '授课教师',
  ASSISTANT: '助教',
}

const selectedCourse = computed(
  () => courses.value.find((course) => course.id === selectedCourseId.value) ?? null,
)
/** 只认可与当前所选课程一致详情，避免快速切换课程时旧详情影响删除入口判断。 */
const selectedCourseDetail = computed(() =>
  courseDetail.value && courseDetail.value.id === selectedCourseId.value ? courseDetail.value : null,
)
const currentUserId = computed(() => authStore.user?.id ?? null)
const isAdmin = computed(() => authStore.roles.includes('ADMIN'))
const myTeamRole = computed<TeachingTeamRole | null>(() => {
  const detail = selectedCourseDetail.value
  if (!detail || currentUserId.value == null) return null
  return detail.teachingTeam.find((member) => member.userId === currentUserId.value)?.teamRole ?? null
})
/**
 * 与后端 MessageService 的删除规则对齐：作者本人可删；课程负责人（LEAD_TEACHER）或管理员可删本课程任意留言。
 * 这里只用于前端入口展示与提示，实际删除仍由服务端校验。
 */
const canManageCourse = computed(() => isAdmin.value || myTeamRole.value === 'LEAD_TEACHER')
const myTeamRoleLabel = computed(() => {
  if (accessLoading.value) return '校验中…'
  if (isAdmin.value) {
    return myTeamRole.value ? `管理员 · ${teamRoleLabels[myTeamRole.value]}` : '管理员'
  }
  if (accessError.value) return '校验失败'
  return myTeamRole.value ? teamRoleLabels[myTeamRole.value] : '未匹配到教学团队身份'
})
const permissionNote = computed(() => {
  if (canManageCourse.value) {
    if (isAdmin.value) {
      return '当前账号具有管理员权限，可删除本课程任意主留言与回复；删除前会二次确认，删除后不可恢复。'
    }
    return '你是本课程负责人，可删除本课程任意主留言与回复；删除前会二次确认，删除后不可恢复。'
  }
  return '普通教学团队成员仅可删除本人发表的主留言与回复；删除他人留言需由课程负责人或管理员操作，最终以服务端校验为准。'
})

function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleString('zh-CN', { hour12: false })
}

function courseStatusLabel(status: string): string {
  return courseStatusLabels[status as CourseStatus] ?? status
}

function displayNameOf(message: MessageData): string {
  return message.authorDisplayName || `用户 #${message.authorId}`
}

function canDelete(message: MessageData): boolean {
  if (currentUserId.value != null && message.authorId === currentUserId.value) return true
  return canManageCourse.value
}

/** 让尚未返回的旧详情请求失效，并清空当前课程的权限状态。 */
function resetAccessState(): void {
  accessLoadSeq += 1
  courseDetail.value = null
  accessError.value = ''
  accessLoading.value = false
}

/** 让尚未返回的旧留言请求失效，并清空列表与错误提示。 */
function clearMessages(): void {
  messagesLoadSeq += 1
  messages.value = []
  total.value = 0
  error.value = ''
  loading.value = false
}

async function loadCourseAccess(courseId: number): Promise<void> {
  const seq = ++accessLoadSeq
  accessLoading.value = true
  accessError.value = ''
  try {
    const data = await getCourseApi(courseId)
    if (seq !== accessLoadSeq || courseId !== selectedCourseId.value) return
    courseDetail.value = data
  } catch (err) {
    if (seq !== accessLoadSeq || courseId !== selectedCourseId.value) return
    courseDetail.value = null
    accessError.value = getErrorMessage(err, '无法校验课程管理权限，仅展示本人留言的删除入口')
  } finally {
    if (seq === accessLoadSeq) {
      accessLoading.value = false
    }
  }
}

async function refreshCurrent(): Promise<void> {
  const courseId = selectedCourseId.value
  if (courseId == null) return
  // 权限校验失败不阻塞留言列表加载，前端会退回到只展示本人留言的删除入口。
  await Promise.all([loadCourseAccess(courseId), loadMessages()])
}

/**
 * 只加载当前教师所在教学团队的课程（后端按教学团队过滤，最多前 100 条）。
 * 所选课程发出后，留言列表仍由后端按课程可见性规则校验。
 */
async function loadCourses(): Promise<void> {
  const seq = ++coursesLoadSeq
  coursesLoading.value = true
  coursesError.value = ''
  try {
    const data = await listCoursesApi({ page: 1, size: 100 })
    if (seq !== coursesLoadSeq) return
    courses.value = data.records
    const selectionValid = data.records.some((course) => course.id === selectedCourseId.value)
    if (!selectionValid) {
      selectedCourseId.value = data.records[0]?.id
      page.value = 1
      clearMessages()
      resetAccessState()
    }
    if (selectedCourseId.value == null) {
      clearMessages()
      resetAccessState()
      return
    }
    await refreshCurrent()
  } catch (err) {
    if (seq !== coursesLoadSeq) return
    coursesError.value = getErrorMessage(err, '无法加载授课课程，请稍后重试')
    if (!courses.value.length) {
      clearMessages()
      resetAccessState()
    }
  } finally {
    if (seq === coursesLoadSeq) {
      coursesLoading.value = false
    }
  }
}

async function loadMessages(): Promise<void> {
  const courseId = selectedCourseId.value
  if (courseId == null) {
    clearMessages()
    return
  }
  const seq = ++messagesLoadSeq
  loading.value = true
  error.value = ''
  try {
    const data = await listMessagesApi({ courseId, page: page.value, size: pageSize.value })
    // 快速切换课程、翻页或刷新时丢弃过期响应，避免旧数据覆盖当前视图。
    if (seq !== messagesLoadSeq || courseId !== selectedCourseId.value) return
    messages.value = data.records
    total.value = data.total
  } catch (err) {
    if (seq !== messagesLoadSeq || courseId !== selectedCourseId.value) return
    messages.value = []
    total.value = 0
    error.value = getErrorMessage(err, '无法加载课程留言，请稍后重试')
  } finally {
    if (seq === messagesLoadSeq) {
      loading.value = false
    }
  }
}

function handleCourseChange(): void {
  page.value = 1
  clearMessages()
  resetAccessState()
  void refreshCurrent()
}

function handlePageChange(value: number): void {
  page.value = value
  void loadMessages()
}

function handlePageSizeChange(value: number): void {
  pageSize.value = value
  page.value = 1
  void loadMessages()
}

/** 删除后若当前页已空（例如删除本页唯一一条主留言），回退到仍有数据的最后一页。 */
async function reloadAfterDelete(): Promise<void> {
  await loadMessages()
  if (!error.value && messages.value.length === 0 && total.value > 0 && page.value > 1) {
    page.value = Math.max(1, Math.ceil(total.value / pageSize.value))
    await loadMessages()
  }
}

async function handleDelete(message: MessageData): Promise<void> {
  if (deletingId.value !== null) return
  const isReply = message.parentId != null
  const replyCount = message.replies.length
  const tip = isReply
    ? '删除后不可恢复，确定删除这条回复吗？'
    : replyCount > 0
      ? `该留言下还有 ${replyCount} 条回复，删除主留言会一并删除这些回复，且不可恢复。确定删除吗？`
      : '删除后不可恢复，确定删除这条留言吗？'
  deletingId.value = message.id
  try {
    await ElMessageBox.confirm(tip, isReply ? '删除回复' : '删除留言', {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    deletingId.value = null
    return
  }
  try {
    await deleteMessageApi(message.id)
    ElMessage.success(isReply ? '回复已删除' : '留言已删除')
    await reloadAfterDelete()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, isReply ? '删除回复失败，请稍后重试' : '删除留言失败，请稍后重试'))
  } finally {
    deletingId.value = null
  }
}

onMounted(() => {
  void loadCourses()
})
</script>

<template>
  <ExamShell
    role-label="教师"
    title="课程留言管理"
    subtitle="查看所授课程的主留言与回复，及时清理无效或不当内容；删除前需二次确认，权限最终由服务端校验。"
    back-to="/teacher"
    eyebrow="SPM · 课程留言管理"
    :icon="ChatDotRound"
  >
    <section class="exam-panel">
      <div class="message-head">
        <div>
          <h2>选择课程</h2>
          <span class="exam-muted">只显示你所在教学团队的课程；教师查看所授课程留言，删除权限以服务端校验为准。</span>
        </div>
        <div class="exam-actions">
          <el-select
            v-model="selectedCourseId"
            :loading="coursesLoading"
            :disabled="!courses.length || coursesLoading"
            filterable
            placeholder="请选择授课课程"
            style="width: 320px"
            @change="handleCourseChange"
          >
            <el-option
              v-for="course in courses"
              :key="course.id"
              :value="course.id"
              :label="`${course.title}（${course.courseCode}）`"
            />
          </el-select>
          <el-button :icon="Refresh" :loading="coursesLoading" @click="loadCourses">刷新课程</el-button>
        </div>
      </div>
      <el-alert
        v-if="coursesError"
        :title="coursesError"
        type="error"
        :closable="false"
        show-icon
        style="margin-top: 12px"
      />
      <el-empty
        v-else-if="!coursesLoading && courses.length === 0"
        description="暂无授课课程，请先到“课程与教学团队”新建课程或加入教学团队。"
      />
      <template v-else-if="selectedCourse">
        <div class="message-course-line">
          <span><strong>当前课程：</strong>{{ selectedCourse.courseCode }} · {{ selectedCourse.title }}</span>
          <span><strong>课程状态：</strong>{{ courseStatusLabel(selectedCourse.status) }}</span>
          <span><strong>我的身份：</strong>{{ myTeamRoleLabel }}</span>
          <span><strong>主留言总数：</strong>{{ total }}</span>
        </div>
        <p v-if="!accessLoading && !accessError" class="message-permission-note">{{ permissionNote }}</p>
      </template>
      <el-alert
        v-if="accessError"
        :title="accessError"
        type="warning"
        :closable="false"
        show-icon
        style="margin-top: 12px"
      />
    </section>

    <section v-if="selectedCourseId != null" v-loading="loading" class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>课程留言</h2>
          <span class="exam-muted">共 {{ total }} 条主留言；主留言按发表时间倒序，回复按发表时间正序展示，回复数为主留言下的一层回复数量</span>
        </div>
        <el-button :icon="Refresh" :loading="loading || accessLoading" @click="refreshCurrent">刷新留言</el-button>
      </div>
      <el-alert
        v-if="error"
        :title="error"
        type="error"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />
      <div v-if="!loading && !error && !messages.length" class="exam-empty">
        当前课程还没有学员留言。
      </div>
      <div v-else-if="!error && messages.length" class="message-list">
        <article v-for="message in messages" :key="message.id" class="message-card">
          <header class="message-card__meta">
            <div class="message-card__author">
              <span class="message-avatar" aria-hidden="true">{{ displayNameOf(message).slice(0, 1) }}</span>
              <div class="message-author-meta">
                <div class="message-author-line">
                  <strong>{{ displayNameOf(message) }}</strong>
                  <el-tag v-if="message.authorId === currentUserId" size="small" effect="plain">本人</el-tag>
                  <el-tag size="small" type="info" effect="plain">{{ message.replies.length }} 条回复</el-tag>
                </div>
                <small class="exam-muted">主留言 #{{ message.id }} · {{ formatDate(message.createdAt) }}</small>
              </div>
            </div>
            <div class="exam-actions">
              <el-button
                v-if="canDelete(message)"
                link
                type="danger"
                :icon="Delete"
                :loading="deletingId === message.id"
                :disabled="deletingId !== null && deletingId !== message.id"
                @click="handleDelete(message)"
              >
                删除
              </el-button>
              <!-- 权限详情返回前，不对他人留言的删除权限做错误断言 -->
              <span v-else-if="accessLoading" class="message-no-permission">权限校验中…</span>
              <el-tooltip v-else content="仅留言作者、课程负责人或管理员可删除" placement="top">
                <span class="message-no-permission">不可删除</span>
              </el-tooltip>
            </div>
          </header>
          <p class="message-card__content">{{ message.content }}</p>

          <div v-if="message.replies.length" class="message-replies">
            <div v-for="reply in message.replies" :key="reply.id" class="message-reply">
              <div class="message-card__meta">
                <div class="message-reply__author">
                  <strong>{{ displayNameOf(reply) }}</strong>
                  <el-tag v-if="reply.authorId === currentUserId" size="small" effect="plain">本人</el-tag>
                  <small class="exam-muted">回复 #{{ reply.id }} · {{ formatDate(reply.createdAt) }}</small>
                </div>
                <div class="exam-actions">
                  <el-button
                    v-if="canDelete(reply)"
                    link
                    type="danger"
                    size="small"
                    :icon="Delete"
                    :loading="deletingId === reply.id"
                    :disabled="deletingId !== null && deletingId !== reply.id"
                    @click="handleDelete(reply)"
                  >
                    删除
                  </el-button>
                  <span v-else-if="accessLoading" class="message-no-permission">权限校验中…</span>
                  <el-tooltip v-else content="仅回复作者、课程负责人或管理员可删除" placement="top">
                    <span class="message-no-permission">不可删除</span>
                  </el-tooltip>
                </div>
              </div>
              <p class="message-reply__content">{{ reply.content }}</p>
            </div>
          </div>
        </article>
      </div>
      <div class="message-pagination">
        <span class="exam-muted">共 {{ total }} 条主留言</span>
        <el-pagination
          :current-page="page"
          :page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          :total="total"
          :disabled="loading"
          layout="sizes, prev, pager, next"
          background
          @current-change="handlePageChange"
          @size-change="handlePageSizeChange"
        />
      </div>
    </section>
  </ExamShell>
</template>

<style scoped>
.message-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
}

.message-head h2 {
  margin: 0 0 4px;
  font-size: 18px;
}

.message-course-line {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 24px;
  padding-top: 14px;
  margin-top: 14px;
  color: #55687e;
  font-size: 12px;
  border-top: 1px dashed #dfe7ee;
}

.message-course-line strong {
  color: #293e55;
}

.message-permission-note {
  margin: 10px 0 0;
  color: #7d8e9f;
  font-size: 12px;
  line-height: 1.8;
}

.message-list {
  display: grid;
  gap: 12px;
}

.message-card {
  padding: 14px 16px;
  background: #f8fafc;
  border: 1px solid #e4ebf2;
  border-radius: 10px;
}

.message-card__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 12px;
}

.message-card__author {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.message-author-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  line-height: 1.25;
}

.message-author-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.message-author-line strong {
  color: #1f3349;
  font-size: 14px;
}

.message-avatar {
  display: grid;
  flex: none;
  place-items: center;
  width: 30px;
  height: 30px;
  color: #0f766e;
  font-size: 13px;
  font-weight: 700;
  background: #e9f7f5;
  border-radius: 50%;
}

.message-card__content {
  margin: 10px 0 0 39px;
  color: #1f3349;
  font-size: 14px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.message-replies {
  display: grid;
  gap: 8px;
  padding: 10px 12px;
  margin: 12px 0 0 39px;
  background: #f1f5f9;
  border-left: 3px solid #b7d9d5;
  border-radius: 8px;
}

.message-reply {
  padding-bottom: 8px;
  border-bottom: 1px dashed #d7e1ea;
}

.message-reply:last-child {
  padding-bottom: 0;
  border-bottom: 0;
}

.message-reply__author {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.message-reply__author strong {
  color: #213a54;
  font-size: 13px;
}

.message-reply__content {
  margin: 6px 0 0;
  color: #33475c;
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

.message-no-permission {
  color: #98a5b2;
  font-size: 12px;
  cursor: help;
}

.message-pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 14px;
}

@media (max-width: 720px) {
  .message-card__content,
  .message-replies {
    margin-left: 0;
  }
}
</style>
