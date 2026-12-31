<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChatDotRound, Delete, Refresh } from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { listMyEnrollmentsApi } from '@/api/course'
import { createMessageApi, deleteMessageApi, listMessagesApi } from '@/api/message'
import type { MessageData } from '@/types/message'
import { useAuthStore } from '@/stores/auth'
import { getErrorMessage } from '@/utils/request'

interface CourseOption {
  id: number
  courseCode: string
  title: string
}

const PAGE_SIZE = 10
const MAX_CONTENT_LENGTH = 1000

const authStore = useAuthStore()

const courses = ref<CourseOption[]>([])
const coursesLoading = ref(false)
const coursesError = ref('')
const selectedCourseId = ref<number | undefined>(undefined)

const messages = ref<MessageData[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const error = ref('')

const composerContent = ref('')
const publishing = ref(false)

const replyTargetId = ref<number | null>(null)
const replyContent = ref('')
const replying = ref(false)

let messageLoadSeq = 0

const selectedCourse = computed(
  () => courses.value.find((course) => course.id === selectedCourseId.value) ?? null,
)
const currentUserId = computed(() => authStore.user?.id ?? null)
const isAdmin = computed(() => authStore.roles.includes('ADMIN'))

function formatDate(value: string): string {
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

function displayNameOf(message: MessageData): string {
  return message.authorDisplayName || `用户 #${message.authorId}`
}

function canDelete(message: MessageData): boolean {
  // 作者本人或平台管理员；课程负责人（LEAD_TEACHER）的删除权限由后端按课程访问规则判定，学员端不展示该入口。
  return message.authorId === currentUserId.value || isAdmin.value
}

/**
 * 只加载当前学员已选的课程（最多前 100 条）；留言列表与发表都受后端课程可见性规则约束。
 */
async function loadCourses(): Promise<void> {
  coursesLoading.value = true
  coursesError.value = ''
  try {
    const data = await listMyEnrollmentsApi({ page: 1, size: 100 })
    const seen = new Set<number>()
    const options: CourseOption[] = []
    for (const enrollment of data.records) {
      if (seen.has(enrollment.courseId)) continue
      seen.add(enrollment.courseId)
      options.push({
        id: enrollment.courseId,
        courseCode: enrollment.course.courseCode,
        title: enrollment.course.title,
      })
    }
    courses.value = options
    if (!options.some((course) => course.id === selectedCourseId.value)) {
      selectedCourseId.value = options[0]?.id
    }
    if (selectedCourseId.value == null) {
      messages.value = []
      total.value = 0
      return
    }
    page.value = 1
    await loadMessages()
  } catch (err) {
    coursesError.value = getErrorMessage(err, '无法加载已选课程，请稍后重试')
  } finally {
    coursesLoading.value = false
  }
}

async function loadMessages(): Promise<void> {
  const courseId = selectedCourseId.value
  if (courseId == null) {
    messages.value = []
    total.value = 0
    return
  }
  const seq = ++messageLoadSeq
  loading.value = true
  error.value = ''
  try {
    const data = await listMessagesApi({ courseId, page: page.value, size: PAGE_SIZE })
    // 快速切换课程或翻页时丢弃过期响应，避免旧课程数据覆盖当前视图。
    if (seq !== messageLoadSeq || courseId !== selectedCourseId.value) return
    messages.value = data.records
    total.value = data.total
  } catch (err) {
    if (seq !== messageLoadSeq) return
    messages.value = []
    total.value = 0
    error.value = getErrorMessage(err, '无法加载课程留言，请稍后重试')
  } finally {
    if (seq === messageLoadSeq) {
      loading.value = false
    }
  }
}

function resetReply(): void {
  replyTargetId.value = null
  replyContent.value = ''
}

function handleCourseChange(): void {
  page.value = 1
  resetReply()
  void loadMessages()
}

function handlePageChange(value: number): void {
  page.value = value
  resetReply()
  void loadMessages()
}

/** 删除后若当前页已空（例如删除本页唯一一条主留言），回退到仍有数据的最后一页。 */
async function reloadAfterDelete(): Promise<void> {
  await loadMessages()
  if (!error.value && messages.value.length === 0 && total.value > 0 && page.value > 1) {
    page.value = Math.max(1, Math.ceil(total.value / PAGE_SIZE))
    await loadMessages()
  }
}

async function publishMessage(): Promise<void> {
  const courseId = selectedCourseId.value
  if (courseId == null) {
    ElMessage.warning('请先选择一门已选课程')
    return
  }
  const content = composerContent.value.trim()
  if (!content) {
    ElMessage.warning('留言内容不能为空')
    return
  }
  if (content.length > MAX_CONTENT_LENGTH) {
    ElMessage.warning(`留言内容不能超过 ${MAX_CONTENT_LENGTH} 个字符`)
    return
  }
  publishing.value = true
  try {
    await createMessageApi({ courseId, content })
    ElMessage.success('留言已发表')
    composerContent.value = ''
    page.value = 1
    resetReply()
    await loadMessages()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '留言发表失败，请稍后重试'))
  } finally {
    publishing.value = false
  }
}

function startReply(message: MessageData): void {
  if (replyTargetId.value === message.id) {
    resetReply()
    return
  }
  replyTargetId.value = message.id
  replyContent.value = ''
}

async function submitReply(): Promise<void> {
  const courseId = selectedCourseId.value
  const parentId = replyTargetId.value
  if (courseId == null || parentId == null) return
  const content = replyContent.value.trim()
  if (!content) {
    ElMessage.warning('回复内容不能为空')
    return
  }
  if (content.length > MAX_CONTENT_LENGTH) {
    ElMessage.warning(`回复内容不能超过 ${MAX_CONTENT_LENGTH} 个字符`)
    return
  }
  replying.value = true
  try {
    await createMessageApi({ courseId, parentId, content })
    ElMessage.success('回复已发表')
    resetReply()
    await loadMessages()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '回复发表失败，请稍后重试'))
  } finally {
    replying.value = false
  }
}

async function handleDelete(message: MessageData): Promise<void> {
  const isReply = message.parentId !== null
  const replyCount = message.replies.length
  const tip = !isReply && replyCount > 0
    ? `该留言下还有 ${replyCount} 条回复，删除主留言会一并删除这些回复，且不可恢复。确定删除吗？`
    : '删除后不可恢复，确定删除这条留言吗？'
  try {
    await ElMessageBox.confirm(tip, '删除留言', {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await deleteMessageApi(message.id)
    ElMessage.success('留言已删除')
    if (replyTargetId.value === message.id) {
      resetReply()
    }
    await reloadAfterDelete()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '删除留言失败，请稍后重试'))
  }
}

onMounted(loadCourses)
</script>

<template>
  <ExamShell
    role-label="学员"
    title="课程留言板"
    subtitle="在已选课程中提问、回复同学；留言作者本人或课程管理者可以删除留言。"
    back-to="/student"
    eyebrow="SPM · 课程留言板"
    :icon="ChatDotRound"
  >
    <section class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>选择课程</h2>
          <span class="exam-muted">仅列出当前账号已选的课程；未选课或课程未发布时无法查看和发表留言。</span>
        </div>
        <el-button :icon="Refresh" :loading="coursesLoading" @click="loadCourses">刷新课程</el-button>
      </div>
      <el-alert
        v-if="coursesError"
        :title="coursesError"
        type="error"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />
      <el-alert
        v-else-if="!coursesLoading && !courses.length"
        title="暂无已选课程。选课成功后即可在这里查看和发表课程留言。"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />
      <el-select
        v-model="selectedCourseId"
        :loading="coursesLoading"
        :disabled="!courses.length"
        placeholder="请选择已选课程"
        style="width: 100%; max-width: 440px"
        @change="handleCourseChange"
      >
        <el-option
          v-for="course in courses"
          :key="course.id"
          :label="`${course.courseCode} · ${course.title}`"
          :value="course.id"
        />
      </el-select>
    </section>

    <template v-if="selectedCourseId != null">
      <section class="exam-panel">
        <div class="exam-panel__head">
          <div>
            <h2>发表留言</h2>
            <span class="exam-muted">
              当前课程：{{ selectedCourse ? `${selectedCourse.courseCode} · ${selectedCourse.title}` : `#${selectedCourseId}` }}
            </span>
          </div>
        </div>
        <el-input
          v-model="composerContent"
          type="textarea"
          :rows="3"
          :maxlength="MAX_CONTENT_LENGTH"
          show-word-limit
          resize="vertical"
          :disabled="publishing"
          placeholder="写下你的问题或想法；发表后作者为当前登录账号，不可编辑，仅作者本人或课程管理者可删除。"
        />
        <div class="message-composer__actions">
          <span class="exam-muted">支持对主留言进行一层回复；删除主留言会连同其回复一并删除。</span>
          <el-button
            type="primary"
            :loading="publishing"
            :disabled="!composerContent.trim()"
            @click="publishMessage"
          >
            发表留言
          </el-button>
        </div>
      </section>

      <section v-loading="loading" class="exam-panel">
        <div class="exam-panel__head">
          <div>
            <h2>课程留言</h2>
            <span class="exam-muted">共 {{ total }} 条主留言；主留言按发表时间倒序，回复按发表时间正序展示</span>
          </div>
          <el-button :icon="Refresh" :loading="loading" @click="loadMessages">刷新留言</el-button>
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
          这门课还没有留言，来发表第一条吧。
        </div>
        <div v-else-if="messages.length" class="message-list">
          <article v-for="message in messages" :key="message.id" class="message-card">
            <header class="message-card__meta">
              <div class="message-card__author">
                <span class="message-avatar">{{ displayNameOf(message).slice(0, 1) }}</span>
                <div>
                  <strong>{{ displayNameOf(message) }}</strong>
                  <small class="exam-muted">{{ formatDate(message.createdAt) }}</small>
                </div>
              </div>
              <div class="exam-actions">
                <el-button link type="primary" @click="startReply(message)">
                  {{ replyTargetId === message.id ? '收起回复' : '回复' }}
                </el-button>
                <el-button
                  v-if="canDelete(message)"
                  link
                  type="danger"
                  :icon="Delete"
                  @click="handleDelete(message)"
                >
                  删除
                </el-button>
              </div>
            </header>
            <p class="message-card__content">{{ message.content }}</p>

            <div v-if="message.replies.length || replyTargetId === message.id" class="message-replies">
              <div v-for="reply in message.replies" :key="reply.id" class="message-reply">
                <div class="message-card__meta">
                  <div class="message-card__author">
                    <strong>{{ displayNameOf(reply) }}</strong>
                    <small class="exam-muted">回复 · {{ formatDate(reply.createdAt) }}</small>
                  </div>
                  <el-button
                    v-if="canDelete(reply)"
                    link
                    type="danger"
                    :icon="Delete"
                    @click="handleDelete(reply)"
                  >
                    删除
                  </el-button>
                </div>
                <p class="message-reply__content">{{ reply.content }}</p>
              </div>

              <div v-if="replyTargetId === message.id" class="message-reply-editor">
                <el-input
                  v-model="replyContent"
                  type="textarea"
                  :rows="2"
                  :maxlength="MAX_CONTENT_LENGTH"
                  show-word-limit
                  resize="vertical"
                  :disabled="replying"
                  :placeholder="`回复 @${displayNameOf(message)}：仅支持一层回复，回复会显示在该留言下方`"
                />
                <div class="message-composer__actions">
                  <span class="exam-muted">回复作者为当前登录账号，展示你的显示名。</span>
                  <div class="exam-actions">
                    <el-button :disabled="replying" @click="resetReply">取消</el-button>
                    <el-button
                      type="primary"
                      :loading="replying"
                      :disabled="!replyContent.trim()"
                      @click="submitReply"
                    >
                      发表回复
                    </el-button>
                  </div>
                </div>
              </div>
            </div>
          </article>
        </div>
        <div v-if="total > PAGE_SIZE" class="message-pagination">
          <el-pagination
            background
            layout="prev, pager, next"
            :current-page="page"
            :page-size="PAGE_SIZE"
            :total="total"
            :disabled="loading"
            @current-change="handlePageChange"
          />
        </div>
      </section>
    </template>
  </ExamShell>
</template>

<style scoped>
.message-composer__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 10px;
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
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.message-card__author {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.message-card__author > div {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1.25;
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

.message-reply__content {
  margin: 6px 0 0;
  color: #33475c;
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

.message-reply-editor {
  padding-top: 2px;
}

.message-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

@media (max-width: 720px) {
  .message-card__content,
  .message-replies {
    margin-left: 0;
  }
}
</style>
