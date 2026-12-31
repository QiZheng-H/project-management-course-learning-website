<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Delete,
  Download,
  EditPen,
  FolderOpened,
  Plus,
  Refresh,
  Search,
  UploadFilled,
  View,
} from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import ResourcePreviewDialog from '@/components/preview/ResourcePreviewDialog.vue'
import { listCoursesApi } from '@/api/course'
import {
  cancelResourceUploadApi,
  completeResourceUploadApi,
  deleteResourceApi,
  downloadResourceApi,
  getResourcePolicyApi,
  initResourceUploadApi,
  listResourcesApi,
  updateResourceApi,
  uploadResourcePartApi,
} from '@/api/resource'
import type { CourseSummary } from '@/types/course'
import type {
  ResourceData,
  ResourcePolicy,
  ResourceStatus,
  ResourceUploadData,
} from '@/types/resource'
import { getErrorMessage } from '@/utils/request'

type UploadPhase = 'IDLE' | 'HASHING' | 'UPLOADING' | 'PAUSED' | 'COMPLETED'

const courses = ref<CourseSummary[]>([])
const coursesLoading = ref(false)
const selectedCourseId = ref<number | undefined>(undefined)
const policy = ref<ResourcePolicy | null>(null)
const error = ref('')

const resources = ref<ResourceData[]>([])
const resourcesLoading = ref(false)
const keyword = ref('')
const statusFilter = ref<ResourceStatus | ''>('')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)
const downloadingId = ref<number | null>(null)
const previewVisible = ref(false)
const previewResource = ref<ResourceData | null>(null)

const uploadVisible = ref(false)
const uploading = ref(false)
const uploadPhase = ref<UploadPhase>('IDLE')
const uploadError = ref('')
const uploadMessage = ref('')
const selectedFile = ref<File | null>(null)
const fileHash = ref('')
const fileInput = ref<HTMLInputElement | null>(null)
const activeUploadId = ref<number | null>(null)
const uploadedResourceId = ref<number | null>(null)
const uploadProgress = reactive({
  uploadedBytes: 0,
  totalBytes: 0,
  uploadedParts: [] as number[],
  totalParts: 0,
})
const uploadForm = reactive({
  title: '',
  description: '',
})

const editVisible = ref(false)
const editSaving = ref(false)
const editingId = ref<number | null>(null)
const editForm = reactive({
  title: '',
  description: '',
  status: 'DRAFT' as ResourceStatus,
})

const selectedCourse = computed(
  () => courses.value.find((course) => course.id === selectedCourseId.value) ?? null,
)
const statusLabels: Record<ResourceStatus, string> = {
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  ARCHIVED: '已归档',
}
const statusTypes: Record<ResourceStatus, 'info' | 'success' | 'warning'> = {
  DRAFT: 'info',
  PUBLISHED: 'success',
  ARCHIVED: 'warning',
}
const acceptExtensions = computed(() =>
  (policy.value?.allowedExtensions ?? ['.docx', '.pptx', '.md']).join(','),
)
const progressPercent = computed(() => {
  if (uploadPhase.value === 'COMPLETED') return 100
  if (uploadProgress.totalBytes <= 0) return 0
  return Math.min(99, Math.round((uploadProgress.uploadedBytes / uploadProgress.totalBytes) * 100))
})
const uploadActionLabel = computed(() =>
  uploadPhase.value === 'PAUSED' ? '继续上传（断点续传）' : '开始上传',
)

function formatBytes(value: number): string {
  if (!Number.isFinite(value) || value < 0) return '—'
  if (value < 1024) return `${value} B`
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KiB`
  return `${(value / 1024 / 1024).toFixed(2)} MiB`
}

function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

function statusLabel(status: string): string {
  return statusLabels[status as ResourceStatus] ?? status
}

function statusType(status: string): 'info' | 'success' | 'warning' {
  return statusTypes[status as ResourceStatus] ?? 'info'
}

function extensionOf(fileName: string): string {
  const lower = fileName.toLowerCase()
  const dot = lower.lastIndexOf('.')
  return dot <= 0 ? '' : lower.slice(dot)
}

async function loadPolicy(): Promise<void> {
  try {
    policy.value = await getResourcePolicyApi()
  } catch (err) {
    error.value = getErrorMessage(err, '无法获取资源上传策略')
  }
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
      resources.value = []
      total.value = 0
    } else {
      await loadResources()
    }
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载可管理的课程')
  } finally {
    coursesLoading.value = false
  }
}

async function handleCourseChange(): Promise<void> {
  page.value = 1
  keyword.value = ''
  statusFilter.value = ''
  await loadResources()
}

async function loadResources(reset = false): Promise<void> {
  if (selectedCourseId.value == null) {
    resources.value = []
    total.value = 0
    return
  }
  if (reset) page.value = 1
  resourcesLoading.value = true
  error.value = ''
  try {
    const data = await listResourcesApi({
      courseId: selectedCourseId.value,
      keyword: keyword.value.trim() || undefined,
      status: statusFilter.value || undefined,
      page: page.value,
      size: pageSize.value,
    })
    resources.value = data.records
    total.value = data.total
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载课程资源')
  } finally {
    resourcesLoading.value = false
  }
}

function searchResources(): void {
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

function resetUploadState(): void {
  uploadPhase.value = 'IDLE'
  uploadError.value = ''
  uploadMessage.value = ''
  selectedFile.value = null
  fileHash.value = ''
  activeUploadId.value = null
  uploadedResourceId.value = null
  uploadProgress.uploadedBytes = 0
  uploadProgress.totalBytes = 0
  uploadProgress.uploadedParts = []
  uploadProgress.totalParts = 0
}

function openUploadDialog(): void {
  if (selectedCourseId.value == null) {
    ElMessage.warning('请先选择课程')
    return
  }
  resetUploadState()
  uploadForm.title = ''
  uploadForm.description = ''
  uploadVisible.value = true
  void nextTick(() => {
    if (fileInput.value) fileInput.value.value = ''
  })
}

function chooseFile(): void {
  fileInput.value?.click()
}

function onFileChange(event: Event): void {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0] ?? null
  if (!file) return
  const allowed = policy.value?.allowedExtensions ?? ['.docx', '.pptx', '.md']
  if (!allowed.includes(extensionOf(file.name))) {
    ElMessage.warning(`只支持 ${allowed.join('、')} 文件`)
    target.value = ''
    return
  }
  if (policy.value && file.size > policy.value.maxFileSizeBytes) {
    ElMessage.warning(`文件不能超过 ${formatBytes(policy.value.maxFileSizeBytes)}`)
    target.value = ''
    return
  }
  if (file.size <= 0) {
    ElMessage.warning('不能上传空文件')
    target.value = ''
    return
  }
  resetUploadState()
  selectedFile.value = file
  if (!uploadForm.title.trim()) {
    uploadForm.title = file.name.replace(/\.[^.]+$/, '').slice(0, 200)
  }
  uploadProgress.totalBytes = file.size
}

function bytesToHex(buffer: ArrayBuffer): string {
  return Array.from(new Uint8Array(buffer))
    .map((byte) => byte.toString(16).padStart(2, '0'))
    .join('')
}

async function sha256Hex(file: File): Promise<string> {
  if (!globalThis.crypto?.subtle) {
    throw new Error('当前浏览器环境不支持 Web Crypto SHA-256，请使用现代浏览器')
  }
  const digest = await globalThis.crypto.subtle.digest('SHA-256', await file.arrayBuffer())
  return bytesToHex(digest)
}

function applyServerState(state: ResourceUploadData): void {
  activeUploadId.value = state.uploadId
  uploadProgress.totalBytes = state.fileSize
  uploadProgress.totalParts = state.totalParts
  uploadProgress.uploadedParts = [...state.uploadedParts]
  uploadProgress.uploadedBytes = state.status === 'COMPLETED' ? state.fileSize : state.uploadedBytes
}

async function startUpload(): Promise<void> {
  const file = selectedFile.value
  if (!file || selectedCourseId.value == null) {
    ElMessage.warning('请选择文件')
    return
  }
  if (!uploadForm.title.trim()) {
    ElMessage.warning('请填写资源标题')
    return
  }
  uploading.value = true
  uploadError.value = ''
  uploadMessage.value = ''
  try {
    uploadPhase.value = 'HASHING'
    if (!fileHash.value) {
      fileHash.value = await sha256Hex(file)
    }
    uploadPhase.value = 'UPLOADING'
    let state = await initResourceUploadApi({
      courseId: selectedCourseId.value,
      title: uploadForm.title.trim(),
      description: uploadForm.description.trim() || null,
      fileName: file.name,
      fileSize: file.size,
      sha256: fileHash.value,
    })
    applyServerState(state)
    if (state.status === 'COMPLETED') {
      uploadedResourceId.value = state.resourceId
      uploadPhase.value = 'COMPLETED'
      uploadMessage.value = `秒传成功：已创建资源 #${state.resourceId}（草稿）`
      ElMessage.success('相同内容已存在，秒传成功')
      await loadResources()
      return
    }

    const done = new Set(state.uploadedParts)
    for (let partNumber = 1; partNumber <= state.totalParts; partNumber += 1) {
      if (done.has(partNumber)) continue
      const from = (partNumber - 1) * state.chunkSize
      const to = Math.min(file.size, from + state.chunkSize)
      state = await uploadResourcePartApi(state.uploadId, partNumber, file.slice(from, to))
      done.add(partNumber)
      applyServerState(state)
    }
    const completed = await completeResourceUploadApi(state.uploadId)
    applyServerState(completed)
    uploadedResourceId.value = completed.resourceId
    uploadPhase.value = 'COMPLETED'
    uploadMessage.value = `上传完成：已创建资源 #${completed.resourceId}（草稿）`
    ElMessage.success('资源上传完成，默认为草稿，请发布后供学员查看')
    await loadResources()
  } catch (err) {
    uploadPhase.value = 'PAUSED'
    uploadError.value = getErrorMessage(err, '上传中断，请稍后继续')
    uploadMessage.value = uploadProgress.uploadedBytes > 0
      ? `已上传 ${formatBytes(uploadProgress.uploadedBytes)}。保持此页面或重新选择同一文件后点击“继续上传”，服务端会从断点补传缺失分片。`
      : ''
    ElMessage.error(uploadError.value)
  } finally {
    uploading.value = false
  }
}

async function cancelUpload(): Promise<void> {
  if (activeUploadId.value == null) {
    uploadPhase.value = 'IDLE'
    return
  }
  try {
    await cancelResourceUploadApi(activeUploadId.value)
    ElMessage.success('已取消本次上传并清理分片')
    uploadPhase.value = 'IDLE'
    uploadError.value = ''
    uploadMessage.value = ''
    activeUploadId.value = null
    uploadProgress.uploadedBytes = 0
    uploadProgress.uploadedParts = []
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '取消上传失败'))
  }
}

function openEditDialog(resource: ResourceData): void {
  editingId.value = resource.id
  editForm.title = resource.title
  editForm.description = resource.description ?? ''
  editForm.status = resource.status
  editVisible.value = true
}

async function saveResourceEdit(): Promise<void> {
  if (editingId.value == null) return
  if (!editForm.title.trim()) {
    ElMessage.warning('资源标题不能为空')
    return
  }
  editSaving.value = true
  try {
    await updateResourceApi(editingId.value, {
      title: editForm.title.trim(),
      description: editForm.description.trim() || null,
      status: editForm.status,
    })
    ElMessage.success('资源信息已保存')
    editVisible.value = false
    await loadResources()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '保存资源失败'))
  } finally {
    editSaving.value = false
  }
}

async function updateStatus(resource: ResourceData, status: ResourceStatus): Promise<void> {
  try {
    await updateResourceApi(resource.id, {
      title: resource.title,
      description: resource.description,
      status,
    })
    ElMessage.success(status === 'PUBLISHED' ? '资源已发布，学员现在可以看到' : '资源已撤回为草稿')
    await loadResources()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '更新资源状态失败'))
  }
}

async function removeResource(resource: ResourceData): Promise<void> {
  try {
    await ElMessageBox.confirm('删除后学员和教师都将无法再访问该资源，且不能恢复。', '确认删除资源', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deleteResourceApi(resource.id)
    ElMessage.success('资源已删除')
    if (resources.value.length === 1 && page.value > 1) page.value -= 1
    await loadResources()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '删除资源失败'))
  }
}

async function downloadResource(resource: ResourceData): Promise<void> {
  downloadingId.value = resource.id
  try {
    const blob = await downloadResourceApi(resource.id)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = resource.fileName
    document.body.appendChild(link)
    link.click()
    link.remove()
    URL.revokeObjectURL(url)
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '下载资源失败'))
  } finally {
    downloadingId.value = null
  }
}

function openPreview(resource: ResourceData): void {
  previewResource.value = resource
  previewVisible.value = true
}

onMounted(async () => {
  await loadPolicy()
  await loadCourses()
})
</script>

<template>
  <ExamShell
    role-label="教师"
    title="资源与公告管理 · 课程资源"
    subtitle="维护课程资源元数据、直传/分片上传、断点续传与发布状态；支持在线预览（docx/pptx/md）与下载原文件。"
    back-to="/teacher"
    eyebrow="SPM · 课程资源"
    :icon="FolderOpened"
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
      <div class="resource-head">
        <div>
          <h2>选择课程</h2>
          <span class="exam-muted">教师只看所属教学团队课程；资源可管理全部状态，学员只读已发布资源。</span>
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
      <div v-else-if="selectedCourse && policy" class="resource-policy">
        <span><strong>当前课程：</strong>{{ selectedCourse.title }}</span>
        <span><strong>白名单：</strong>{{ policy.allowedExtensions.join(' / ') }}</span>
        <span><strong>单文件上限：</strong>{{ formatBytes(policy.maxFileSizeBytes) }}</span>
        <span><strong>分片大小：</strong>{{ formatBytes(policy.chunkSizeBytes) }}（服务端支持断点续传）</span>
      </div>
    </section>

    <section class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>课程资源</h2>
          <span class="exam-muted">共 {{ total }} 个资源；上传成功默认为草稿，发布后学员端才可见。</span>
        </div>
        <el-button type="primary" :icon="Plus" :disabled="selectedCourseId == null" @click="openUploadDialog">
          上传资源
        </el-button>
      </div>
      <div class="exam-toolbar">
        <el-input
          v-model="keyword"
          clearable
          placeholder="按资源标题或原始文件名查询"
          style="width: 260px"
          @keyup.enter="searchResources"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-select v-model="statusFilter" clearable placeholder="全部状态" style="width: 140px" @change="searchResources">
          <el-option label="草稿" value="DRAFT" />
          <el-option label="已发布" value="PUBLISHED" />
          <el-option label="已归档" value="ARCHIVED" />
        </el-select>
        <el-button :icon="Search" @click="searchResources">查询</el-button>
        <el-button :icon="Refresh" :loading="resourcesLoading" @click="loadResources()">刷新</el-button>
      </div>
      <el-table v-loading="resourcesLoading" :data="resources" stripe>
        <el-table-column prop="id" label="编号" width="78" align="center" />
        <el-table-column label="资源" min-width="290">
          <template #default="{ row }">
            <strong class="resource-title">{{ row.title }}</strong>
            <div class="resource-file">
              <el-tag size="small" effect="plain">{{ row.extension }}</el-tag>
              <span>{{ row.fileName }}</span>
            </div>
            <small v-if="row.description" class="resource-desc">{{ row.description }}</small>
          </template>
        </el-table-column>
        <el-table-column label="大小" width="110" align="right">
          <template #default="{ row }">{{ formatBytes(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" effect="plain">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="SHA-256" width="130" align="center">
          <template #default="{ row }"><code :title="row.sha256">{{ row.sha256.slice(0, 12) }}…</code></template>
        </el-table-column>
        <el-table-column label="更新时间" min-width="165">
          <template #default="{ row }">{{ formatDate(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="336" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" :icon="EditPen" @click="openEditDialog(row)">编辑</el-button>
            <el-button link type="primary" size="small" :icon="View" @click="openPreview(row)">预览</el-button>
            <el-button
              link
              type="primary"
              size="small"
              :icon="Download"
              :loading="downloadingId === row.id"
              @click="downloadResource(row)"
            >
              下载
            </el-button>
            <el-button
              v-if="row.status === 'DRAFT'"
              link
              type="success"
              size="small"
              @click="updateStatus(row, 'PUBLISHED')"
            >
              发布
            </el-button>
            <el-button
              v-else-if="row.status === 'PUBLISHED'"
              link
              type="warning"
              size="small"
              @click="updateStatus(row, 'DRAFT')"
            >
              撤回
            </el-button>
            <el-button link type="danger" size="small" :icon="Delete" @click="removeResource(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <div class="exam-empty">当前课程还没有资源。点击“上传资源”支持直传或分片断点续传。</div>
        </template>
      </el-table>
      <div class="resource-pagination">
        <span class="exam-muted">共 {{ total }} 个资源</span>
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
      v-model="uploadVisible"
      title="上传课程资源"
      width="680px"
      :close-on-click-modal="false"
      :close-on-press-escape="!uploading"
      :show-close="!uploading"
    >
      <el-form label-position="top">
        <el-form-item label="所属课程">
          <span>{{ selectedCourse?.title }}（{{ selectedCourse?.courseCode }}）</span>
        </el-form-item>
        <el-form-item label="资源标题" required>
          <el-input v-model="uploadForm.title" maxlength="200" show-word-limit placeholder="例如：第一章 范围管理讲义" />
        </el-form-item>
        <el-form-item label="资源描述（可选）">
          <el-input v-model="uploadForm.description" type="textarea" :rows="2" maxlength="2000" show-word-limit />
        </el-form-item>
      </el-form>

      <input
        ref="fileInput"
        class="resource-file-input"
        type="file"
        :accept="acceptExtensions"
        @change="onFileChange"
      />
      <div class="resource-upload-row">
        <el-button :icon="UploadFilled" :disabled="uploading || uploadPhase === 'COMPLETED'" @click="chooseFile">
          选择文件
        </el-button>
        <span v-if="selectedFile" class="resource-upload-file">
          {{ selectedFile.name }} · {{ formatBytes(selectedFile.size) }}
        </span>
        <span v-else class="exam-muted">支持 {{ acceptExtensions }}；文件在浏览器端计算 SHA-256 后按服务端分片大小上传。</span>
      </div>

      <div v-if="uploadPhase !== 'IDLE'" class="resource-progress">
        <div class="resource-progress__head">
          <span v-if="uploadPhase === 'HASHING'">正在计算文件 SHA-256…</span>
          <span v-else-if="uploadPhase === 'PAUSED'">上传已中断，可继续断点续传</span>
          <span v-else-if="uploadPhase === 'COMPLETED'">上传完成</span>
          <span v-else>正在上传：已有 {{ uploadProgress.uploadedParts.length }} / {{ uploadProgress.totalParts }} 片</span>
          <strong>{{ progressPercent }}%</strong>
        </div>
        <el-progress :percentage="progressPercent" :status="uploadPhase === 'COMPLETED' ? 'success' : uploadPhase === 'PAUSED' ? 'exception' : ''" />
        <small v-if="fileHash" class="resource-hash">SHA-256：{{ fileHash }}</small>
      </div>
      <el-alert v-if="uploadError" :title="uploadError" type="error" :closable="false" show-icon style="margin-top: 12px" />
      <el-alert v-if="uploadMessage" :title="uploadMessage" type="success" :closable="false" show-icon style="margin-top: 12px" />
      <template #footer>
        <el-button v-if="uploadPhase === 'UPLOADING' || uploadPhase === 'PAUSED'" :disabled="uploading" @click="cancelUpload">
          取消本次上传
        </el-button>
        <el-button :disabled="uploading" @click="uploadVisible = false">关闭</el-button>
        <el-button
          v-if="uploadPhase !== 'COMPLETED'"
          type="primary"
          :icon="UploadFilled"
          :loading="uploading"
          :disabled="!selectedFile || uploadPhase === 'HASHING'"
          @click="startUpload"
        >
          {{ uploadActionLabel }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editVisible" title="编辑资源" width="600px" :close-on-click-modal="false">
      <el-form label-position="top">
        <el-form-item label="资源标题" required>
          <el-input v-model="editForm.title" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="资源描述">
          <el-input v-model="editForm.description" type="textarea" :rows="3" maxlength="2000" show-word-limit />
        </el-form-item>
        <el-form-item label="发布状态">
          <el-radio-group v-model="editForm.status">
            <el-radio-button value="DRAFT">草稿</el-radio-button>
            <el-radio-button value="PUBLISHED">已发布</el-radio-button>
            <el-radio-button value="ARCHIVED">已归档</el-radio-button>
          </el-radio-group>
          <span class="resource-edit-hint">仅“已发布”资源在学员端可见；文件本体和 SHA-256 本次不修改。</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="editSaving" @click="saveResourceEdit">保存</el-button>
      </template>
    </el-dialog>

    <ResourcePreviewDialog
      v-model="previewVisible"
      :resource="previewResource"
      :downloading="previewResource !== null && downloadingId === previewResource.id"
      :download-disabled="downloadingId !== null && downloadingId !== previewResource?.id"
      @download="downloadResource"
    />
  </ExamShell>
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

.resource-policy {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 24px;
  padding-top: 14px;
  margin-top: 14px;
  color: #55687e;
  font-size: 12px;
  border-top: 1px dashed #dfe7ee;
}

.resource-policy strong {
  color: #293e55;
}

.resource-title {
  display: block;
  font-size: 14px;
  font-weight: 650;
}

.resource-file {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-top: 4px;
  color: #62768b;
  font-size: 12px;
}

.resource-desc {
  display: block;
  margin-top: 4px;
  color: #8a98a8;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 420px;
}

.resource-pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 14px;
}

.resource-file-input {
  display: none;
}

.resource-upload-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  background: #f7f9fb;
  border: 1px solid #e4ebf1;
  border-radius: 9px;
}

.resource-upload-file {
  color: #36516d;
  font-size: 13px;
}

.resource-progress {
  padding: 14px;
  margin-top: 14px;
  background: #f7f9fb;
  border: 1px solid #e4ebf1;
  border-radius: 9px;
}

.resource-progress__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
  color: #37506b;
  font-size: 13px;
}

.resource-hash {
  display: block;
  margin-top: 8px;
  color: #8c9aab;
  word-break: break-all;
}

.resource-edit-hint {
  display: block;
  width: 100%;
  margin: 7px 0 0;
  color: #8796a7;
  font-size: 12px;
}
</style>
