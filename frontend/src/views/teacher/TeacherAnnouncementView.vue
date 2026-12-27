<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Bell,
  Delete,
  EditPen,
  Plus,
  Refresh,
  Star,
  StarFilled,
} from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { listCoursesApi } from '@/api/course'
import {
  createAnnouncementApi,
  deleteAnnouncementApi,
  listAnnouncementsApi,
  pinAnnouncementApi,
  updateAnnouncementApi,
} from '@/api/announcement'
import type { CourseSummary } from '@/types/course'
import type { AnnouncementData, AnnouncementStatus } from '@/types/announcement'
import { getErrorMessage } from '@/utils/request'

const courses = ref<CourseSummary[]>([])
const coursesLoading = ref(false)
const selectedCourseId = ref<number | undefined>(undefined)
const announcements = ref<AnnouncementData[]>([])
const loading = ref(false)
const error = ref('')
const statusFilter = ref<AnnouncementStatus | ''>('')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)

const formVisible = ref(false)
const formSaving = ref(false)
const editingId = ref<number | null>(null)
const form = reactive({
  title: '',
  content: '',
  status: 'DRAFT' as AnnouncementStatus,
  pinned: false,
})

const selectedCourse = computed(
  () => courses.value.find((course) => course.id === selectedCourseId.value) ?? null,
)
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
const dialogTitle = computed(() => (editingId.value == null ? '新建课程公告' : '编辑课程公告'))

function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

function statusLabel(status: string): string {
  return statusLabels[status as AnnouncementStatus] ?? status
}

function statusType(status: string): 'info' | 'success' | 'warning' {
  return statusTypes[status as AnnouncementStatus] ?? 'info'
}

async function loadCourses(): Promise<void> {
  coursesLoading.value = true
  error.value = ''
  try {
    const data = await listCoursesApi({ page: 1, size: 100 })
    courses.value = data.records
    if (!data.records.some((course) => course.id === selectedCourseId.value)) {
      selectedCourseId.value = data.records[0]?.id
    }
    if (selectedCourseId.value == null) {
      announcements.value = []
      total.value = 0
    } else {
      await loadAnnouncements()
    }
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载可管理的课程')
  } finally {
    coursesLoading.value = false
  }
}

async function handleCourseChange(): Promise<void> {
  page.value = 1
  statusFilter.value = ''
  await loadAnnouncements()
}

async function loadAnnouncements(reset = false): Promise<void> {
  if (selectedCourseId.value == null) {
    announcements.value = []
    total.value = 0
    return
  }
  if (reset) page.value = 1
  loading.value = true
  error.value = ''
  try {
    const data = await listAnnouncementsApi({
      courseId: selectedCourseId.value,
      status: statusFilter.value || undefined,
      page: page.value,
      size: pageSize.value,
    })
    announcements.value = data.records
    total.value = data.total
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载课程公告')
  } finally {
    loading.value = false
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

function openCreateDialog(): void {
  if (selectedCourseId.value == null) {
    ElMessage.warning('请先选择课程')
    return
  }
  editingId.value = null
  form.title = ''
  form.content = ''
  form.status = 'DRAFT'
  form.pinned = false
  formVisible.value = true
}

function openEditDialog(item: AnnouncementData): void {
  editingId.value = item.id
  form.title = item.title
  form.content = item.content
  form.status = item.status
  form.pinned = item.pinned
  formVisible.value = true
}

async function saveAnnouncement(): Promise<void> {
  if (selectedCourseId.value == null) return
  if (!form.title.trim()) {
    ElMessage.warning('请填写公告标题')
    return
  }
  if (!form.content.trim()) {
    ElMessage.warning('请填写公告内容')
    return
  }
  formSaving.value = true
  try {
    if (editingId.value == null) {
      await createAnnouncementApi({
        courseId: selectedCourseId.value,
        title: form.title.trim(),
        content: form.content.trim(),
        status: form.status,
        pinned: form.pinned,
      })
      ElMessage.success(form.status === 'PUBLISHED' ? '公告已创建并发布' : '公告草稿已保存')
    } else {
      await updateAnnouncementApi(editingId.value, {
        title: form.title.trim(),
        content: form.content.trim(),
        status: form.status,
        pinned: form.pinned,
      })
      ElMessage.success('公告已保存')
    }
    formVisible.value = false
    await loadAnnouncements()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '保存公告失败'))
  } finally {
    formSaving.value = false
  }
}

async function changeStatus(item: AnnouncementData, target: AnnouncementStatus): Promise<void> {
  try {
    await updateAnnouncementApi(item.id, {
      title: item.title,
      content: item.content,
      status: target,
      pinned: item.pinned,
    })
    ElMessage.success(target === 'PUBLISHED' ? '公告已发布，学员端可见' : '公告已撤回为草稿')
    await loadAnnouncements()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '更新公告状态失败'))
  }
}

async function togglePin(item: AnnouncementData): Promise<void> {
  try {
    await pinAnnouncementApi(item.id, !item.pinned)
    ElMessage.success(item.pinned ? '已取消置顶' : '公告已置顶')
    await loadAnnouncements()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '更新置顶状态失败'))
  }
}

async function removeAnnouncement(item: AnnouncementData): Promise<void> {
  try {
    await ElMessageBox.confirm('删除后公告不可恢复，学员端也将不可见。', '确认删除公告', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deleteAnnouncementApi(item.id)
    ElMessage.success('公告已删除')
    if (announcements.value.length === 1 && page.value > 1) page.value -= 1
    await loadAnnouncements()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '删除公告失败'))
  }
}

onMounted(() => {
  void loadCourses()
})
</script>

<template>
  <ExamShell
    role-label="教师"
    title="资源与公告管理 · 课程公告"
    subtitle="发布、撤回、置顶与维护课程公告；置顶只改变排序，不绕过发布门槛，学员端只看到已发布公告。"
    back-to="/teacher"
    eyebrow="SPM · 课程公告"
    :icon="Bell"
  >
    <el-alert
      v-if="error"
      :title="error"
      type="error"
      :closable="false"
      show-icon
      style="margin-bottom: 16px"
    />

    <section class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>选择课程</h2>
          <span class="exam-muted">只显示当前教师所属教学团队课程；发布状态与置顶操作会立即保存并在学员端生效。</span>
        </div>
        <div class="exam-actions">
          <el-select
            v-model="selectedCourseId"
            :loading="coursesLoading"
            filterable
            placeholder="请选择课程"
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
      <el-empty v-if="!coursesLoading && courses.length === 0" description="暂无可管理的课程，请先到“课程与教学团队”新建课程。" />
      <div v-else-if="selectedCourse" class="announcement-course-line">
        <span><strong>当前课程：</strong>{{ selectedCourse.title }}</span>
        <span><strong>状态：</strong>{{ selectedCourse.status }}</span>
        <span><strong>公告总数：</strong>{{ total }}</span>
      </div>
    </section>

    <section class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>课程公告</h2>
          <span class="exam-muted">排序：置顶优先，其次按发布时间/更新时间倒序；草稿即使置顶也不对学员显示。</span>
        </div>
        <el-button type="primary" :icon="Plus" :disabled="selectedCourseId == null" @click="openCreateDialog">
          新建公告
        </el-button>
      </div>
      <div class="exam-toolbar">
        <el-select v-model="statusFilter" clearable placeholder="全部状态" style="width: 150px" @change="loadAnnouncements(true)">
          <el-option label="草稿" value="DRAFT" />
          <el-option label="已发布" value="PUBLISHED" />
          <el-option label="已归档" value="ARCHIVED" />
        </el-select>
        <el-button :icon="Refresh" :loading="loading" @click="loadAnnouncements()">刷新</el-button>
      </div>
      <el-table v-loading="loading" :data="announcements" stripe>
        <el-table-column label="置顶" width="86" align="center">
          <template #default="{ row }">
            <el-button
              circle
              text
              :icon="row.pinned ? StarFilled : Star"
              :type="row.pinned ? 'warning' : 'info'"
              :title="row.pinned ? '点击取消置顶' : '点击置顶'"
              @click="togglePin(row)"
            />
          </template>
        </el-table-column>
        <el-table-column label="公告" min-width="350">
          <template #default="{ row }">
            <div class="announcement-title">
              <el-tag v-if="row.pinned" size="small" type="warning" effect="plain">置顶</el-tag>
              <strong>{{ row.title }}</strong>
            </div>
            <p class="announcement-preview">{{ row.content }}</p>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" effect="plain">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="发布时间" min-width="165">
          <template #default="{ row }">{{ formatDate(row.publishedAt) }}</template>
        </el-table-column>
        <el-table-column label="更新时间" min-width="165">
          <template #default="{ row }">{{ formatDate(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="265" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" :icon="EditPen" @click="openEditDialog(row)">编辑</el-button>
            <el-button
              v-if="row.status !== 'PUBLISHED'"
              link
              type="success"
              size="small"
              @click="changeStatus(row, 'PUBLISHED')"
            >
              发布
            </el-button>
            <el-button v-else link type="warning" size="small" @click="changeStatus(row, 'DRAFT')">
              撤回
            </el-button>
            <el-button link type="danger" size="small" :icon="Delete" @click="removeAnnouncement(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <div class="exam-empty">当前课程暂无公告。点击“新建公告”后会先创建草稿，不会直接向学员公开。</div>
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

    <el-dialog v-model="formVisible" :title="dialogTitle" width="700px" :close-on-click-modal="false">
      <el-form label-position="top">
        <el-form-item label="所属课程">
          <span>{{ selectedCourse?.title }}（{{ selectedCourse?.courseCode }}）</span>
        </el-form-item>
        <el-form-item label="公告标题" required>
          <el-input v-model="form.title" maxlength="200" show-word-limit placeholder="例如：本周在线小测安排" />
        </el-form-item>
        <el-form-item label="公告内容" required>
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="9"
            maxlength="20000"
            show-word-limit
            placeholder="填写公告正文；支持 Markdown 源文，首尾空白会被去除"
          />
        </el-form-item>
        <div class="announcement-form-row">
          <el-form-item label="发布状态" required>
            <el-radio-group v-model="form.status">
              <el-radio-button value="DRAFT">草稿</el-radio-button>
              <el-radio-button value="PUBLISHED">已发布</el-radio-button>
              <el-radio-button value="ARCHIVED">已归档</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="置顶排序">
            <el-switch v-model="form.pinned" active-text="置顶" inactive-text="普通" />
          </el-form-item>
        </div>
        <p class="announcement-form-hint">
          首次切到“已发布”时写入发布时间；后续保持已发布不刷新原发布时间；草稿/归档会清空发布时间。置顶只影响排序，草稿被置顶仍不会对学员显示。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="formSaving" @click="saveAnnouncement">
          {{ form.status === 'PUBLISHED' ? '保存并发布' : '保存公告' }}
        </el-button>
      </template>
    </el-dialog>
  </ExamShell>
</template>

<style scoped>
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

.announcement-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.announcement-title strong {
  font-size: 14px;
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
}

.announcement-pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 14px;
}

.announcement-form-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 28px;
}

.announcement-form-hint {
  margin: 0;
  color: #7d8e9f;
  font-size: 12px;
  line-height: 1.8;
}
</style>
