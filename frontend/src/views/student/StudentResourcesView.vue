<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  Document,
  Download,
  FolderOpened,
  Refresh,
  RefreshLeft,
  Search,
  View,
} from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import ResourcePreviewDialog from '@/components/preview/ResourcePreviewDialog.vue'
import { listMyEnrollmentsApi } from '@/api/course'
import { downloadResourceApi, listResourcesApi } from '@/api/resource'
import type { CourseSummary, EnrollmentData } from '@/types/course'
import type { ResourceData } from '@/types/resource'
import { ApiError, getErrorMessage } from '@/utils/request'

const enrollments = ref<EnrollmentData[]>([])
const coursesLoading = ref(false)
const coursesError = ref('')
const selectedCourseId = ref<number | undefined>(undefined)

const resources = ref<ResourceData[]>([])
const loading = ref(false)
const listError = ref('')
const keyword = ref('')
const appliedKeyword = ref('')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)
const downloadingId = ref<number | null>(null)
const downloadError = ref('')
const previewVisible = ref(false)
const previewResource = ref<ResourceData | null>(null)

let listSeq = 0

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
    return `你已选的 ${hiddenCourseCount.value} 门课程当前均未开放（非已发布状态），暂不可查看课程资源。`
  }
  return '你还没有已选课程，请先到“课程与选课”完成选课后查看课程资源。'
})

function formatBytes(value: number): string {
  if (!Number.isFinite(value) || value < 0) return '—'
  if (value < 1024) return `${value} B`
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KiB`
  return `${(value / 1024 / 1024).toFixed(2)} MiB`
}

function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  return date.toLocaleString('zh-CN', { hour12: false })
}

function resourceTypeLabel(resource: ResourceData): string {
  switch (resource.extension) {
    case '.docx':
      return 'Word 文档'
    case '.pptx':
      return 'PPT 演示文稿'
    case '.md':
      return 'Markdown 文本'
    default:
      return resource.mimeType || '文件'
  }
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
  const message = getErrorMessage(err, '无法加载课程资源，请稍后重试')
  if (err instanceof ApiError && err.status === 404) {
    return `${message}（课程可能已归档或未开放，请刷新课程列表后重试）`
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
      keyword.value = ''
      appliedKeyword.value = ''
      page.value = 1
    }
    if (selectedCourseId.value == null) {
      listSeq += 1
      resources.value = []
      total.value = 0
      listError.value = ''
      downloadError.value = ''
      loading.value = false
    } else {
      await loadResources()
    }
  } catch (err) {
    enrollments.value = []
    listSeq += 1
    resources.value = []
    total.value = 0
    listError.value = ''
    downloadError.value = ''
    loading.value = false
    coursesError.value = getErrorMessage(err, '无法加载已选课程，请稍后重试')
  } finally {
    coursesLoading.value = false
  }
}

function handleCourseChange(): void {
  page.value = 1
  keyword.value = ''
  appliedKeyword.value = ''
  downloadError.value = ''
  void loadResources()
}

async function loadResources(reset = false): Promise<void> {
  if (selectedCourseId.value == null) {
    listSeq += 1
    resources.value = []
    total.value = 0
    loading.value = false
    return
  }
  if (reset) page.value = 1
  const seq = ++listSeq
  loading.value = true
  listError.value = ''
  downloadError.value = ''
  try {
    const data = await listResourcesApi({
      courseId: selectedCourseId.value,
      keyword: appliedKeyword.value || undefined,
      // 学员端显式请求已发布资源；后端对学员同样强制只返回 PUBLISHED。
      status: 'PUBLISHED',
      page: page.value,
      size: pageSize.value,
    })
    if (seq !== listSeq) return
    // 资源被撤回/删除后当前页可能越界，自动回退到最后一页重新加载。
    if (data.records.length === 0 && data.total > 0 && page.value > 1) {
      page.value = Math.max(1, Math.ceil(data.total / pageSize.value))
      await loadResources()
      return
    }
    resources.value = data.records
    total.value = data.total
  } catch (err) {
    if (seq !== listSeq) return
    resources.value = []
    total.value = 0
    listError.value = describeListError(err)
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

function searchResources(): void {
  appliedKeyword.value = keyword.value.trim()
  page.value = 1
  void loadResources()
}

function resetSearch(): void {
  keyword.value = ''
  appliedKeyword.value = ''
  page.value = 1
  void loadResources()
}

function handlePageChange(value: number): void {
  page.value = value
  void loadResources()
}

function handlePageSizeChange(value: number): void {
  pageSize.value = value
  page.value = 1
  void loadResources()
}

function describeDownloadError(err: unknown): string {
  if (err instanceof ApiError) {
    // 下载使用 responseType=blob，错误响应体同样是 Blob，request.ts 无法解析服务端 message，
    // 这里按 HTTP 状态补全对学员更明确的提示。
    if (err.status === 404) {
      return '下载失败：该资源不存在、已被撤回，或你无权访问。请刷新列表后重试。'
    }
    if (err.status === 409) {
      return '下载失败：资源文件暂不可用，请稍后重试。'
    }
    if (err.status === 403) {
      return '下载失败：你无权下载该资源。'
    }
    if (err.status === 401) {
      return '下载失败：登录状态已失效，请重新登录后再试。'
    }
    return `下载失败：${err.message}`
  }
  return `下载失败：${getErrorMessage(err, '请稍后重试')}`
}

async function downloadResource(resource: ResourceData): Promise<void> {
  if (downloadingId.value !== null) return
  downloadingId.value = resource.id
  downloadError.value = ''
  try {
    const blob = await downloadResourceApi(resource.id)
    if (!blob || blob.size === 0) {
      throw new Error('服务端返回了空文件，请稍后重试')
    }
    const url = URL.createObjectURL(blob)
    try {
      const link = document.createElement('a')
      link.href = url
      link.download = resource.fileName || `resource-${resource.id}`
      link.style.display = 'none'
      document.body.appendChild(link)
      link.click()
      link.remove()
    } finally {
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    }
    ElMessage.success(`已开始下载：${resource.fileName}`)
  } catch (err) {
    downloadError.value = describeDownloadError(err)
    ElMessage.error(downloadError.value)
  } finally {
    downloadingId.value = null
  }
}

function openPreview(resource: ResourceData): void {
  previewResource.value = resource
  previewVisible.value = true
}

onMounted(() => {
  void loadCourses()
})
</script>

<template>
  <ExamShell
    role-label="学员"
    title="课程资源"
    subtitle="查看已选课程中已发布的资源，支持在线预览（docx/pptx/md）与下载原文件；仅展示已发布资源。"
    back-to="/student"
    eyebrow="SPM · 课程资源"
    :icon="FolderOpened"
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
      <div class="resource-head">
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
      <div v-else-if="selectedCourse" class="resource-course-line">
        <span><strong>当前课程：</strong>{{ selectedCourse.title }}（{{ selectedCourse.courseCode }}）</span>
        <span v-if="!listError">
          <strong>{{ appliedKeyword ? '筛选结果' : '已发布资源' }}：</strong>
          {{ loading && total === 0 ? '加载中…' : `${total} 个` }}
        </span>
        <span v-if="hiddenCourseCount > 0" class="resource-course-line__note">
          另有 {{ hiddenCourseCount }} 门已选课程当前未开放（非已发布状态），暂不可查看其资源。
        </span>
      </div>
    </section>

    <section v-if="selectedCourse" class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>已发布资源</h2>
          <span class="exam-muted">
            仅展示教师已发布的资源，按最近更新时间倒序；点击“预览”可在线查看（docx/pptx 转 PDF 按页渲染，Markdown 安全渲染），也可下载原文件。
          </span>
        </div>
      </div>
      <div class="exam-toolbar">
        <el-input
          v-model="keyword"
          clearable
          maxlength="100"
          placeholder="按资源标题或原始文件名搜索"
          style="width: 280px"
          @keyup.enter="searchResources"
          @clear="resetSearch"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button type="primary" :icon="Search" :loading="loading" @click="searchResources">搜索</el-button>
        <el-button :icon="RefreshLeft" :disabled="!keyword && !appliedKeyword" @click="resetSearch">
          重置
        </el-button>
        <el-button :icon="Refresh" :loading="loading" @click="loadResources()">刷新列表</el-button>
      </div>
      <el-alert
        v-if="listError"
        :title="listError"
        type="error"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />
      <el-alert
        v-if="downloadError"
        :title="downloadError"
        type="error"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />
      <el-table v-loading="loading" :data="resources" stripe>
        <el-table-column label="资源" min-width="300">
          <template #default="{ row }">
            <strong class="resource-title">{{ row.title }}</strong>
            <div class="resource-file">
              <el-icon :size="13"><Document /></el-icon>
              <span :title="row.fileName">{{ row.fileName }}</span>
            </div>
            <small v-if="row.description" class="resource-desc" :title="row.description">
              {{ row.description }}
            </small>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="128" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.extension }}</el-tag>
            <div class="resource-type">{{ resourceTypeLabel(row) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="大小" width="108" align="right">
          <template #default="{ row }">{{ formatBytes(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column label="上传时间" min-width="170">
          <template #default="{ row }">{{ formatDate(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="最近更新" min-width="170">
          <template #default="{ row }">{{ formatDate(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="224" fixed="right" align="center">
          <template #default="{ row }">
            <el-button
              type="primary"
              size="small"
              :icon="View"
              @click="openPreview(row)"
            >
              预览
            </el-button>
            <el-button
              plain
              size="small"
              :icon="Download"
              :loading="downloadingId === row.id"
              :disabled="downloadingId !== null && downloadingId !== row.id"
              @click="downloadResource(row)"
            >
              {{ downloadingId === row.id ? '下载中…' : '下载原文件' }}
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <div class="exam-empty">
            <template v-if="listError">资源加载失败，请点击“刷新列表”或稍后重试。</template>
            <template v-else-if="appliedKeyword">
              没有找到与“{{ appliedKeyword }}”匹配的已发布资源。
              <el-button link type="primary" @click="resetSearch">清空搜索条件</el-button>
            </template>
            <template v-else>当前课程暂无已发布资源。教师发布资源后会显示在这里。</template>
          </div>
        </template>
      </el-table>
      <div class="resource-pagination">
        <span class="exam-muted">
          共 {{ total }} 个资源<template v-if="appliedKeyword">（关键字：{{ appliedKeyword }}）</template>
        </span>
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
  </ExamShell>
  <ResourcePreviewDialog
    v-model="previewVisible"
    :resource="previewResource"
    :downloading="previewResource !== null && downloadingId === previewResource.id"
    :download-disabled="downloadingId !== null && downloadingId !== previewResource?.id"
    @download="downloadResource"
  />
</template>

<style scoped>
.resource-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
}

.resource-head h2 {
  margin: 0 0 4px;
  font-size: 18px;
}

.resource-course-line {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 24px;
  padding-top: 14px;
  margin-top: 14px;
  color: #55687e;
  font-size: 12px;
  border-top: 1px dashed #dfe7ee;
}

.resource-course-line strong {
  color: #293e55;
}

.resource-course-line__note {
  color: #a16207;
}

.resource-title {
  display: block;
  font-size: 14px;
  font-weight: 650;
  word-break: break-word;
}

.resource-file {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 4px;
  color: #62768b;
  font-size: 12px;
  word-break: break-all;
}

.resource-desc {
  display: block;
  margin-top: 4px;
  overflow: hidden;
  color: #8a98a8;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 420px;
}

.resource-type {
  margin-top: 5px;
  color: #7a8999;
  font-size: 11px;
  line-height: 1.4;
}

.resource-pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 14px;
}
</style>
