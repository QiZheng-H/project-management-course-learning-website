<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Bell, Refresh, StarFilled, View } from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { listMyEnrollmentsApi } from '@/api/course'
import { getAnnouncementApi, listAnnouncementsApi } from '@/api/announcement'
import type { CourseSummary, EnrollmentData } from '@/types/course'
import type { AnnouncementData, AnnouncementStatus } from '@/types/announcement'
import { ApiError, getErrorMessage } from '@/utils/request'

const enrollments = ref<EnrollmentData[]>([])
const coursesLoading = ref(false)
const coursesError = ref('')
const selectedCourseId = ref<number | undefined>(undefined)

const announcements = ref<AnnouncementData[]>([])
const loading = ref(false)
const listError = ref('')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detail = ref<AnnouncementData | null>(null)
const detailTargetId = ref<number | null>(null)

let listSeq = 0
let detailSeq = 0

// 后端 /enrollments/me 会返回全部已选课程；只有“已选且课程 PUBLISHED”的课程对学员可见，
// 因此这里只把已发布课程放进下拉，其余课程以提示形式说明，避免选中后必然 404。
const courses = computed<CourseSummary[]>(() =>
  enrollments.value
    .filter((item) => item.course.status === 'PUBLISHED')
    .map((item) => item.course),
)
const hiddenCourseCount = computed(
  () => enrollments.value.filter((item) => item.course.status !== 'PUBLISHED').length,
)
const selectedCourse = computed(
  () => courses.value.find((course) => course.id === selectedCourseId.value) ?? null,
)
const emptyCoursesText = computed(() => {
  if (hiddenCourseCount.value > 0) {
    return `你已选的 ${hiddenCourseCount.value} 门课程当前均未开放（非已发布状态），暂不可查看课程公告。`
  }
  return '你还没有已选课程，请先到“课程与选课”完成选课后查看课程公告。'
})
const pinnedOnPage = computed(() => announcements.value.filter((item) => item.pinned).length)
const detailCourseLabel = computed(() => {
  if (!detail.value) return '—'
  const courseId = detail.value.courseId
  const course = courses.value.find((item) => item.id === courseId)
  return course ? `${course.title}（${course.courseCode}）` : `课程 #${courseId}`
})

const statusLabels: Record<AnnouncementStatus, string> = {
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  ARCHIVED: '已归档',
}
const statusTypes: Record<AnnouncementStatus, 'info' | 'success' | 'warning'> = {
  DRAFT: 'info',
  PUBLISHED: 'success',
  ARCHIVED: 'warning',
}

function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  return date.toLocaleString('zh-CN', { hour12: false })
}

function statusLabel(status: string): string {
  return statusLabels[status as AnnouncementStatus] ?? status
}

function statusType(status: string): 'info' | 'success' | 'warning' {
  return statusTypes[status as AnnouncementStatus] ?? 'info'
}

function rowClassName({ row }: { row: AnnouncementData }): string {
  return row.pinned ? 'pinned-row' : ''
}

async function fetchAllEnrollments(): Promise<EnrollmentData[]> {
  const pageSizeForEnrollments = 100
  const first = await listMyEnrollmentsApi({ page: 1, size: pageSizeForEnrollments })
  const all = [...first.records]
  const pageCount = Math.ceil(first.total / pageSizeForEnrollments)
  for (let nextPage = 2; nextPage <= pageCount; nextPage += 1) {
    const next = await listMyEnrollmentsApi({ page: nextPage, size: pageSizeForEnrollments })
    all.push(...next.records)
  }
  return all
}

function describeListError(err: unknown): string {
  const message = getErrorMessage(err, '无法加载课程公告，请稍后重试')
  if (err instanceof ApiError && err.status === 404) {
    return `${message}（课程可能已归档或未开放，请刷新课程列表后重试）`
  }
  return message
}

function describeDetailError(err: unknown): string {
  const message = getErrorMessage(err, '无法加载公告详情，请稍后重试')
  if (err instanceof ApiError && err.status === 404) {
    return `${message}（公告可能已被撤回或删除，请刷新列表后重试）`
  }
  return message
}

async function loadCourses(): Promise<void> {
  coursesLoading.value = true
  coursesError.value = ''
  try {
    enrollments.value = await fetchAllEnrollments()
    if (!courses.value.some((course) => course.id === selectedCourseId.value)) {
      selectedCourseId.value = courses.value[0]?.id
      page.value = 1
    }
    if (selectedCourseId.value == null) {
      listSeq += 1
      announcements.value = []
      total.value = 0
      listError.value = ''
      loading.value = false
    } else {
      await loadAnnouncements()
    }
  } catch (err) {
    enrollments.value = []
    listSeq += 1
    announcements.value = []
    total.value = 0
    listError.value = ''
    loading.value = false
    coursesError.value = getErrorMessage(err, '无法加载已选课程，请稍后重试')
  } finally {
    coursesLoading.value = false
  }
}

function handleCourseChange(): void {
  page.value = 1
  void loadAnnouncements()
}

async function loadAnnouncements(reset = false): Promise<void> {
  if (selectedCourseId.value == null) {
    listSeq += 1
    announcements.value = []
    total.value = 0
    loading.value = false
    return
  }
  if (reset) page.value = 1
  const seq = ++listSeq
  loading.value = true
  listError.value = ''
  try {
    const data = await listAnnouncementsApi({
      courseId: selectedCourseId.value,
      // 学员端显式请求已发布公告；后端对学员同样强制只返回 PUBLISHED。
      status: 'PUBLISHED',
      page: page.value,
      size: pageSize.value,
    })
    if (seq !== listSeq) return
    // 公告被撤回/删除后当前页可能越界，自动回退到最后一页重新加载。
    if (data.records.length === 0 && data.total > 0 && page.value > 1) {
      page.value = Math.max(1, Math.ceil(data.total / pageSize.value))
      await loadAnnouncements()
      return
    }
    announcements.value = data.records
    total.value = data.total
  } catch (err) {
    if (seq !== listSeq) return
    announcements.value = []
    total.value = 0
    listError.value = describeListError(err)
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

function handlePageChange(value: number): void {
  page.value = value
  void loadAnnouncements()
}

function handlePageSizeChange(value: number): void {
  pageSize.value = value
  page.value = 1
  void loadAnnouncements()
}

async function loadDetail(announcementId: number): Promise<void> {
  const seq = ++detailSeq
  detailTargetId.value = announcementId
  detailLoading.value = true
  detailError.value = ''
  try {
    const data = await getAnnouncementApi(announcementId)
    if (seq !== detailSeq) return
    detail.value = data
  } catch (err) {
    if (seq !== detailSeq) return
    detail.value = null
    detailError.value = describeDetailError(err)
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}

function openDetail(item: AnnouncementData): void {
  detail.value = null
  detailError.value = ''
  detailTargetId.value = item.id
  detailVisible.value = true
  void loadDetail(item.id)
}

async function reloadDetail(): Promise<void> {
  if (detailTargetId.value == null) return
  await loadDetail(detailTargetId.value)
}

function handleDetailClosed(): void {
  // 关闭对话框后让在途详情请求失效，避免旧响应回填到下一次打开的公告。
  detailSeq += 1
  detail.value = null
  detailError.value = ''
  detailLoading.value = false
  detailTargetId.value = null
}

onMounted(() => {
  void loadCourses()
})
</script>

<template>
  <ExamShell
    role-label="学员"
    title="课程公告"
    subtitle="查看已选课程中已发布的公告；置顶公告按后端返回顺序优先展示，正文按纯文本安全展示。"
    back-to="/student"
    eyebrow="SPM · 课程公告"
    :icon="Bell"
  >
    <el-alert
      v-if="coursesError"
      :title="coursesError"
      type="error"
      :closable="false"
      show-icon
      style="margin-bottom: 16px"
    />

    <section class="exam-panel">
      <div class="announcement-head">
        <div>
          <h2>选择课程</h2>
          <span class="exam-muted">仅列出你已选且当前已发布的课程；未选课程不在此处显示。</span>
        </div>
        <div class="exam-actions">
          <el-select
            v-model="selectedCourseId"
            :loading="coursesLoading"
            :disabled="courses.length === 0"
            filterable
            placeholder="请选择已选课程"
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
          <el-button :icon="Refresh" :loading="coursesLoading" @click="loadCourses">刷新</el-button>
        </div>
      </div>
      <el-empty
        v-if="!coursesLoading && !coursesError && courses.length === 0"
        :description="emptyCoursesText"
      />
      <div v-else-if="selectedCourse" class="announcement-course-line">
        <span><strong>当前课程：</strong>{{ selectedCourse.title }}（{{ selectedCourse.courseCode }}）</span>
        <template v-if="!listError">
          <span>
            <strong>已发布公告：</strong>{{ loading && total === 0 ? '加载中…' : `${total} 条` }}
          </span>
          <span><strong>本页置顶：</strong>{{ pinnedOnPage }} 条</span>
        </template>
        <span v-if="hiddenCourseCount > 0" class="announcement-course-line__note">
          另有 {{ hiddenCourseCount }} 门已选课程当前未开放（非已发布状态），暂不可查看其公告。
        </span>
      </div>
    </section>

    <section v-if="selectedCourse" class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>已发布公告</h2>
          <span class="exam-muted">
            列表顺序以服务端返回为准：置顶公告优先，其余按发布时间倒序；点击“查看详情”可阅读完整正文。
          </span>
        </div>
        <el-button :icon="Refresh" :loading="loading" @click="loadAnnouncements()">刷新</el-button>
      </div>
      <el-alert
        v-if="listError"
        :title="listError"
        type="error"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />
      <el-table
        v-loading="loading"
        :data="announcements"
        :row-class-name="rowClassName"
      >
        <el-table-column label="置顶" width="88" align="center">
          <template #default="{ row }">
            <el-tag
              v-if="row.pinned"
              type="warning"
              effect="dark"
              size="small"
              :icon="StarFilled"
            >
              置顶
            </el-tag>
            <span v-else class="announcement-unpinned">—</span>
          </template>
        </el-table-column>
        <el-table-column label="公告" min-width="380">
          <template #default="{ row }">
            <div class="announcement-title">
              <el-icon v-if="row.pinned" class="announcement-title__star" :size="15">
                <StarFilled />
              </el-icon>
              <strong>{{ row.title }}</strong>
            </div>
            <p class="announcement-preview">{{ row.content }}</p>
          </template>
        </el-table-column>
        <el-table-column label="发布时间" min-width="170">
          <template #default="{ row }">{{ formatDate(row.publishedAt) }}</template>
        </el-table-column>
        <el-table-column label="最近更新" min-width="170">
          <template #default="{ row }">{{ formatDate(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" :icon="View" @click="openDetail(row)">
              查看详情
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <div class="exam-empty">
            <template v-if="listError">公告加载失败，请点击“刷新”或稍后重试。</template>
            <template v-else>当前课程暂无已发布公告。教师发布公告后会显示在这里。</template>
          </div>
        </template>
      </el-table>
      <div class="announcement-pagination">
        <span class="exam-muted">共 {{ total }} 条公告</span>
        <el-pagination
          :current-page="page"
          :page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="sizes, prev, pager, next"
          background
          @current-change="handlePageChange"
          @size-change="handlePageSizeChange"
        />
      </div>
    </section>

    <el-dialog
      v-model="detailVisible"
      title="公告详情"
      width="720px"
      :close-on-click-modal="false"
      @closed="handleDetailClosed"
    >
      <div v-loading="detailLoading" class="detail-body">
        <div v-if="detailError" class="detail-error">
          <el-alert :title="detailError" type="error" :closable="false" show-icon />
          <el-button
            type="primary"
            plain
            :icon="Refresh"
            :loading="detailLoading"
            @click="reloadDetail"
          >
            重新加载
          </el-button>
        </div>
        <template v-else-if="detail">
          <div class="detail-head">
            <div class="detail-tags">
              <el-tag
                v-if="detail.pinned"
                type="warning"
                effect="dark"
                size="small"
                :icon="StarFilled"
              >
                置顶公告
              </el-tag>
              <el-tag :type="statusType(detail.status)" effect="plain" size="small">
                {{ statusLabel(detail.status) }}
              </el-tag>
              <el-tag type="info" effect="plain" size="small">公告 #{{ detail.id }}</el-tag>
            </div>
            <h3 class="detail-title">{{ detail.title }}</h3>
            <div class="detail-meta">
              <span><strong>所属课程：</strong>{{ detailCourseLabel }}</span>
              <span><strong>发布时间：</strong>{{ formatDate(detail.publishedAt) }}</span>
              <span><strong>最近更新：</strong>{{ formatDate(detail.updatedAt) }}</span>
            </div>
          </div>
          <div class="detail-content">
            <div class="detail-content__head">
              <strong>公告正文</strong>
              <span class="exam-muted">
                按纯文本原样展示，保留原始换行与 Markdown 源文标记，不解析 HTML 或执行脚本。
              </span>
            </div>
            <div class="detail-content__text">{{ detail.content }}</div>
          </div>
        </template>
        <div v-else-if="!detailLoading" class="exam-empty">暂无可展示的公告内容。</div>
      </div>
      <template #footer>
        <el-button
          :icon="Refresh"
          :loading="detailLoading"
          :disabled="detailTargetId == null"
          @click="reloadDetail"
        >
          重新加载
        </el-button>
        <el-button type="primary" @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </ExamShell>
</template>

<style scoped>
.announcement-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
}

.announcement-head h2 {
  margin: 0 0 4px;
  font-size: 18px;
}

.announcement-course-line {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 24px;
  padding-top: 14px;
  margin-top: 14px;
  color: #55687e;
  font-size: 12px;
  border-top: 1px dashed #dfe7ee;
}

.announcement-course-line strong {
  color: #293e55;
}

.announcement-course-line__note {
  color: #a16207;
}

.announcement-title {
  display: flex;
  align-items: center;
  gap: 7px;
}

.announcement-title strong {
  font-size: 14px;
  word-break: break-word;
}

.announcement-title__star {
  flex: none;
  color: #e6a23c;
}

.announcement-preview {
  display: -webkit-box;
  margin: 5px 0 0;
  overflow: hidden;
  color: #6d8094;
  font-size: 12px;
  line-height: 1.6;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  white-space: pre-wrap;
  word-break: break-word;
}

.announcement-unpinned {
  color: #b3bfcb;
}

.announcement-pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 14px;
}

:deep(.el-table__body tr.pinned-row > td.el-table__cell) {
  background: #fffbeb;
}

:deep(.el-table__body tr.pinned-row:hover > td.el-table__cell) {
  background: #fff4d6;
}

:deep(.el-table__body tr.pinned-row > td.el-table__cell:first-child) {
  box-shadow: inset 3px 0 0 #e6a23c;
}

.detail-body {
  min-height: 200px;
}

.detail-error {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 12px;
  padding: 8px 0;
}

.detail-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.detail-title {
  margin: 0 0 12px;
  color: #16253b;
  font-size: 20px;
  line-height: 1.45;
  word-break: break-word;
}

.detail-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 22px;
  padding-bottom: 14px;
  color: #62768b;
  font-size: 12px;
  border-bottom: 1px dashed #dfe7ee;
}

.detail-meta strong {
  color: #293e55;
}

.detail-content {
  margin-top: 16px;
}

.detail-content__head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px 16px;
  margin-bottom: 10px;
}

.detail-content__head strong {
  color: #293e55;
  font-size: 14px;
}

.detail-content__text {
  max-height: 46vh;
  padding: 16px 18px;
  overflow-y: auto;
  color: #2c3e52;
  font-size: 14px;
  line-height: 1.9;
  white-space: pre-wrap;
  word-break: break-word;
  background: #f7f9fb;
  border: 1px solid #e4ebf1;
  border-radius: 9px;
}
</style>
