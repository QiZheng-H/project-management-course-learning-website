<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import {
  ArrowLeft,
  ArrowRight,
  Document,
  Download,
  Loading,
  Refresh,
  WarningFilled,
  ZoomIn,
  ZoomOut,
} from '@element-plus/icons-vue'
import {
  getResourcePreviewApi,
  getResourcePreviewContentApi,
  startResourcePreviewApi,
} from '@/api/resource'
import {
  MAX_PDF_ZOOM,
  MIN_PDF_ZOOM,
  usePdfViewer,
} from '@/composables/usePdfViewer'
import { renderMarkdownSafely } from '@/utils/markdown'
import { ApiError, getErrorMessage } from '@/utils/request'
import type { PreviewFailureCode, ResourceData, ResourcePreviewData } from '@/types/resource'

type PreviewPhase = 'idle' | 'loading' | 'markdown' | 'pdf' | 'failed' | 'error'

const POLL_INTERVAL_MS = 1000
const MAX_POLL_COUNT = 180

const props = withDefaults(
  defineProps<{
    modelValue: boolean
    resource: ResourceData | null
    downloading?: boolean
    downloadDisabled?: boolean
  }>(),
  {
    downloading: false,
    downloadDisabled: false,
  },
)

const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
  (event: 'download', resource: ResourceData): void
}>()

const dialogVisible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

const phase = ref<PreviewPhase>('idle')
const statusText = ref('')
const errorTitle = ref('')
const errorMessage = ref('')
const errorCodeText = ref('')
const errorRetryable = ref(false)
const failedCode = ref<PreviewFailureCode | null>(null)
const markdownHtml = ref('')
const markdownEmpty = ref(false)

const pdfCanvasRef = ref<HTMLCanvasElement | null>(null)
const pdfStageRef = ref<HTMLElement | null>(null)
const {
  pdfDoc,
  pageCount,
  currentPage,
  zoom,
  rendering,
  renderError,
  loadPdf,
  resetViewer,
  render: renderPdf,
  prevPage,
  nextPage,
  zoomIn,
  zoomOut,
} = usePdfViewer(pdfCanvasRef, pdfStageRef)

let session = 0
let pollTimer: number | null = null
let pollTimerResolve: (() => void) | null = null
let resizeObserver: ResizeObserver | null = null
let resizeTimer: number | null = null

const dialogTitle = computed(() =>
  props.resource ? `在线预览 · ${props.resource.fileName}` : '在线预览',
)

const previewKindLabel = computed(() =>
  props.resource?.extension === '.md'
    ? 'Markdown · 白名单安全渲染'
    : 'PDF 在线预览 · LibreOffice 转换 + pdf.js 渲染',
)

const canRetry = computed(
  () => errorRetryable.value && (phase.value === 'failed' || phase.value === 'error'),
)

const footerTip = computed(() => {
  switch (phase.value) {
    case 'loading':
      return '正在生成预览，等待期间可下载原文件。'
    case 'markdown':
      return 'Markdown 已按安全白名单渲染；外部链接在新窗口打开。'
    case 'pdf':
      return 'PDF 按页渲染，支持翻页与缩放；如需打印或完整排版请下载原文件。'
    case 'failed':
    case 'error':
      return '可下载原文件查看完整内容。'
    default:
      return ''
  }
})

function clearTimer(): void {
  if (pollTimer !== null) {
    window.clearTimeout(pollTimer)
    pollTimer = null
  }
  if (pollTimerResolve) {
    const resolve = pollTimerResolve
    pollTimerResolve = null
    resolve()
  }
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => {
    pollTimerResolve = resolve
    pollTimer = window.setTimeout(() => {
      pollTimer = null
      pollTimerResolve = null
      resolve()
    }, ms)
  })
}

function resetErrorState(): void {
  errorTitle.value = ''
  errorMessage.value = ''
  errorCodeText.value = ''
  errorRetryable.value = false
  failedCode.value = null
}

function cleanup(): void {
  session += 1
  clearTimer()
  void resetViewer()
  phase.value = 'idle'
  statusText.value = ''
  markdownHtml.value = ''
  markdownEmpty.value = false
  resetErrorState()
}

function handleLoadError(error: unknown): void {
  phase.value = 'error'
  failedCode.value = null
  if (error instanceof ApiError) {
    errorCodeText.value = String(error.code)
    errorRetryable.value =
      error.status === 0 || error.status === 409 || error.status === 503 || error.status >= 500
    if (error.status === 401) {
      errorTitle.value = '登录状态已失效'
      errorMessage.value = '登录状态已失效，请重新登录后再查看预览。'
      errorRetryable.value = false
    } else if (error.status === 403) {
      errorTitle.value = '无权预览该资源'
      errorMessage.value = error.message || '你无权查看该资源，请确认课程访问范围。'
    } else if (error.status === 404) {
      errorTitle.value = '资源不可见或已删除'
      errorMessage.value = error.message || '资源不存在或你无权访问，请刷新列表后重试。'
    } else if (error.status === 409) {
      errorTitle.value = '预览尚未就绪'
      errorMessage.value = error.message || '预览内容暂未生成完成，请稍后重试或下载原文件。'
    } else if (error.status === 422) {
      errorTitle.value = '该资源暂不支持在线预览'
      errorMessage.value = error.message || '该资源类型或内容无法在线预览，请下载原文件查看。'
    } else if (error.status === 503) {
      errorTitle.value = '预览服务暂不可用'
      errorMessage.value = error.message || '预览转换服务繁忙或不可用，请稍后重试或下载原文件。'
    } else if (error.status === 0) {
      errorTitle.value = '无法连接预览服务'
      errorMessage.value = error.message || '无法连接服务，请确认网络与后端服务后重试。'
    } else {
      errorTitle.value = '预览加载失败'
      errorMessage.value = error.message || '预览加载失败，请稍后重试或下载原文件。'
    }
    return
  }
  errorTitle.value = '预览加载失败'
  errorMessage.value = getErrorMessage(error, '预览加载失败，请稍后重试或下载原文件。')
  errorCodeText.value = ''
  errorRetryable.value = true
}

async function loadMarkdownContent(resource: ResourceData, mySession: number): Promise<void> {
  statusText.value = '正在加载 Markdown 内容…'
  const blob = await getResourcePreviewContentApi(resource.id)
  if (mySession !== session) return
  if (!blob || blob.size === 0) {
    throw new Error('预览内容为空，请重试或下载原文件。')
  }
  const source = await blob.text()
  if (mySession !== session) return
  markdownHtml.value = renderMarkdownSafely(source)
  markdownEmpty.value = source.trim().length === 0
  phase.value = 'markdown'
}

async function loadPdfContent(resource: ResourceData, mySession: number): Promise<void> {
  statusText.value = '正在获取 PDF 预览内容…'
  const blob = await getResourcePreviewContentApi(resource.id)
  if (mySession !== session) return
  if (!blob || blob.size === 0) {
    throw new Error('预览内容为空，请重新生成或下载原文件。')
  }
  const data = new Uint8Array(await blob.arrayBuffer())
  if (mySession !== session) return
  statusText.value = '正在解析并渲染 PDF 页面…'
  await loadPdf(data)
  if (mySession !== session) return
  if (!pdfDoc.value || pageCount.value < 1) {
    throw new Error('PDF 预览内容无法解析，请下载原文件查看。')
  }
  phase.value = 'pdf'
  await nextTick()
  if (mySession !== session) return
  await renderPdf()
}

async function beginPreview(resource: ResourceData): Promise<void> {
  const mySession = ++session
  clearTimer()
  void resetViewer()
  phase.value = 'loading'
  statusText.value = '正在提交预览请求…'
  resetErrorState()
  markdownHtml.value = ''
  markdownEmpty.value = false
  await nextTick()
  if (mySession !== session) return

  try {
    let state: ResourcePreviewData = await startResourcePreviewApi(resource.id)
    if (mySession !== session) return

    let pollCount = 0
    while (state.status === 'QUEUED' || state.status === 'CONVERTING') {
      statusText.value =
        state.status === 'QUEUED'
          ? '已进入转换队列，正在等待可用转换进程…'
          : '正在转换文档（LibreOffice → PDF）…'
      await sleep(POLL_INTERVAL_MS)
      if (mySession !== session) return
      pollCount += 1
      if (pollCount > MAX_POLL_COUNT) {
        phase.value = 'error'
        errorTitle.value = '预览生成超时'
        errorMessage.value = '预览转换等待时间超出预期，请稍后重试，或先下载原文件查看。'
        errorCodeText.value = 'CLIENT_POLL_TIMEOUT'
        errorRetryable.value = true
        return
      }
      state = await getResourcePreviewApi(resource.id)
      if (mySession !== session) return
    }

    if (state.status === 'READY') {
      if (state.renderMode === 'MARKDOWN') {
        await loadMarkdownContent(resource, mySession)
      } else {
        await loadPdfContent(resource, mySession)
      }
      return
    }

    if (state.status === 'FAILED') {
      failedCode.value = state.errorCode
      errorTitle.value = '预览生成失败'
      errorMessage.value = state.message || '预览生成失败，请下载原文件查看完整内容。'
      errorCodeText.value = state.errorCode ?? 'PREVIEW_FAILED'
      errorRetryable.value = state.retryable
      phase.value = 'failed'
      return
    }

    throw new Error('预览服务返回了未就绪状态，请稍后重试。')
  } catch (error) {
    if (mySession !== session) return
    handleLoadError(error)
  }
}

function retry(): void {
  if (props.resource) {
    void beginPreview(props.resource)
  }
}

function handleDownload(): void {
  if (props.resource && !props.downloading && !props.downloadDisabled) {
    emit('download', props.resource)
  }
}

function rerender(): void {
  void renderPdf()
}

function handleOpened(): void {
  if (phase.value === 'pdf') {
    void renderPdf()
  }
  if (!resizeObserver && pdfStageRef.value && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      if (resizeTimer !== null) window.clearTimeout(resizeTimer)
      resizeTimer = window.setTimeout(() => {
        resizeTimer = null
        if (props.modelValue && phase.value === 'pdf' && pdfDoc.value) {
          void renderPdf()
        }
      }, 150)
    })
    resizeObserver.observe(pdfStageRef.value)
  }
}

function handleClosed(): void {
  if (resizeTimer !== null) {
    window.clearTimeout(resizeTimer)
    resizeTimer = null
  }
  cleanup()
}

watch(
  () => [props.modelValue, props.resource?.id ?? 0] as const,
  ([open, resourceId], previous) => {
    const wasOpen = previous?.[0] ?? false
    const previousId = previous?.[1] ?? 0
    if (open && props.resource && (!wasOpen || previousId !== resourceId)) {
      void beginPreview(props.resource)
    } else if (!open && wasOpen) {
      cleanup()
    }
  },
)

onBeforeUnmount(() => {
  cleanup()
  if (resizeObserver) {
    resizeObserver.disconnect()
    resizeObserver = null
  }
  if (resizeTimer !== null) {
    window.clearTimeout(resizeTimer)
    resizeTimer = null
  }
})
</script>

<template>
  <el-dialog
    v-model="dialogVisible"
    :title="dialogTitle"
    width="min(1080px, 94vw)"
    top="4vh"
    class="resource-preview-dialog"
    :close-on-click-modal="false"
    append-to-body
    @opened="handleOpened"
    @closed="handleClosed"
  >
    <div class="preview-shell">
      <div v-if="resource" class="preview-meta">
        <div class="preview-meta__file">
          <el-icon><Document /></el-icon>
          <span :title="resource.fileName">{{ resource.fileName }}</span>
        </div>
        <span class="preview-meta__hint">{{ previewKindLabel }}</span>
      </div>

      <div v-if="phase === 'loading'" class="preview-state">
        <el-icon class="is-loading preview-state__icon"><Loading /></el-icon>
        <p class="preview-state__title">{{ statusText || '正在加载预览…' }}</p>
        <p class="preview-state__desc">
          文档首次转换可能需要数十秒，请保持页面打开；等待期间可随时下载原文件。
        </p>
      </div>

      <div v-else-if="phase === 'markdown'" class="preview-markdown-wrap">
        <el-alert
          v-if="markdownEmpty"
          title="该 Markdown 文件没有可显示的正文内容。"
          type="info"
          :closable="false"
          show-icon
        />
        <article v-else class="preview-markdown" v-html="markdownHtml"></article>
      </div>

      <div v-else-if="phase === 'failed' || phase === 'error'" class="preview-state preview-state--error">
        <el-icon class="preview-state__icon preview-state__icon--error"><WarningFilled /></el-icon>
        <p class="preview-state__title">{{ errorTitle }}</p>
        <p class="preview-state__desc">{{ errorMessage }}</p>
        <p v-if="errorCodeText" class="preview-state__code">错误码：{{ errorCodeText }}</p>
        <p v-if="failedCode" class="preview-state__code">
          失败类型：{{ failedCode }}（{{ errorRetryable ? '可重试' : '建议下载原文件' }}）
        </p>
      </div>

      <div v-show="phase === 'pdf'" class="preview-pdf">
        <div class="preview-pdf__toolbar">
          <el-button-group>
            <el-button
              size="small"
              :icon="ArrowLeft"
              :disabled="rendering || currentPage <= 1"
              @click="prevPage"
            >
              上一页
            </el-button>
            <el-button
              size="small"
              :disabled="rendering || currentPage >= pageCount"
              @click="nextPage"
            >
              下一页<el-icon class="el-icon--right"><ArrowRight /></el-icon>
            </el-button>
          </el-button-group>
          <span class="preview-pdf__indicator">第 {{ currentPage }} / {{ pageCount }} 页</span>
          <div class="preview-pdf__zoom">
            <el-button
              size="small"
              :icon="ZoomOut"
              :disabled="rendering || zoom <= MIN_PDF_ZOOM"
              aria-label="缩小"
              title="缩小"
              @click="zoomOut"
            />
            <span class="preview-pdf__zoom-value" title="相对适应窗口宽度的比例">
              {{ Math.round(zoom * 100) }}%
            </span>
            <el-button
              size="small"
              :icon="ZoomIn"
              :disabled="rendering || zoom >= MAX_PDF_ZOOM"
              aria-label="放大"
              title="放大"
              @click="zoomIn"
            />
          </div>
          <span v-if="rendering" class="preview-pdf__rendering">
            <el-icon class="is-loading"><Loading /></el-icon>
            渲染中…
          </span>
        </div>
        <div ref="pdfStageRef" class="preview-pdf__stage">
          <div v-if="renderError" class="preview-pdf__error">
            <el-icon><WarningFilled /></el-icon>
            <span>{{ renderError }}</span>
            <el-button size="small" type="primary" :icon="Refresh" @click="rerender">
              重新渲染当前页
            </el-button>
          </div>
          <canvas v-show="!renderError" ref="pdfCanvasRef" class="preview-pdf__canvas"></canvas>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="preview-footer">
        <span class="preview-footer__tip">{{ footerTip }}</span>
        <div class="preview-footer__actions">
          <el-button @click="dialogVisible = false">关闭</el-button>
          <el-button
            :icon="Download"
            :loading="downloading"
            :disabled="downloadDisabled"
            @click="handleDownload"
          >
            下载原文件
          </el-button>
          <el-button v-if="canRetry" type="primary" :icon="Refresh" @click="retry">
            {{ phase === 'failed' ? '重新生成' : '重试' }}
          </el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.preview-shell {
  min-height: 260px;
}

.preview-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 6px 16px;
  padding-bottom: 10px;
  margin-bottom: 12px;
  color: #55687e;
  font-size: 12px;
  border-bottom: 1px dashed #dfe7ee;
}

.preview-meta__file {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  color: #293e55;
  font-weight: 600;
  word-break: break-all;
}

.preview-meta__hint {
  color: #7a8999;
}

.preview-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  min-height: 260px;
  padding: 28px 16px;
  text-align: center;
}

.preview-state__icon {
  font-size: 34px;
  color: #0f766e;
}

.preview-state__icon--error {
  color: #c2410c;
}

.preview-state__title {
  margin: 0;
  color: #10233f;
  font-size: 16px;
  font-weight: 650;
}

.preview-state__desc {
  max-width: 560px;
  margin: 0;
  color: #627187;
  font-size: 13px;
  line-height: 1.7;
}

.preview-state__code {
  margin: 0;
  color: #8a98a8;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.preview-markdown-wrap {
  max-height: 68vh;
  padding: 2px 6px 6px;
  overflow: auto;
}

.preview-markdown {
  color: #1f334a;
  font-size: 14px;
  line-height: 1.78;
  word-break: break-word;
}

.preview-markdown :deep(h1),
.preview-markdown :deep(h2),
.preview-markdown :deep(h3),
.preview-markdown :deep(h4) {
  margin: 1.1em 0 0.55em;
  color: #10233f;
  font-weight: 700;
  line-height: 1.35;
}

.preview-markdown :deep(h1) {
  padding-bottom: 8px;
  font-size: 22px;
  border-bottom: 1px solid #e4eaf1;
}

.preview-markdown :deep(h2) {
  font-size: 18px;
}

.preview-markdown :deep(h3) {
  font-size: 16px;
}

.preview-markdown :deep(p) {
  margin: 0.65em 0;
}

.preview-markdown :deep(a) {
  color: #0f766e;
  text-decoration: underline;
  text-underline-offset: 2px;
}

.preview-markdown :deep(blockquote) {
  padding: 8px 14px;
  margin: 0.8em 0;
  color: #55687e;
  background: #f4f7fa;
  border-left: 3px solid #0f766e;
  border-radius: 0 8px 8px 0;
}

.preview-markdown :deep(blockquote p) {
  margin: 0.3em 0;
}

.preview-markdown :deep(code) {
  padding: 2px 6px;
  color: #0f3d3a;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.9em;
  background: #eef4f4;
  border-radius: 5px;
}

.preview-markdown :deep(pre) {
  padding: 12px 14px;
  margin: 0.9em 0;
  overflow-x: auto;
  color: #e2e8f0;
  background: #0f172a;
  border-radius: 10px;
}

.preview-markdown :deep(pre code) {
  padding: 0;
  color: inherit;
  background: transparent;
}

.preview-markdown :deep(ul),
.preview-markdown :deep(ol) {
  padding-left: 1.5em;
  margin: 0.6em 0;
}

.preview-markdown :deep(li) {
  margin: 0.25em 0;
}

.preview-markdown :deep(table) {
  display: block;
  max-width: 100%;
  margin: 0.9em 0;
  overflow-x: auto;
  border-collapse: collapse;
}

.preview-markdown :deep(th),
.preview-markdown :deep(td) {
  padding: 7px 11px;
  font-size: 13px;
  text-align: left;
  border: 1px solid #dfe7ee;
}

.preview-markdown :deep(th) {
  color: #293e55;
  background: #f4f7fa;
}

.preview-markdown :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: 8px;
}

.preview-markdown :deep(hr) {
  margin: 1.4em 0;
  border: none;
  border-top: 1px dashed #dfe7ee;
}

.preview-pdf {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.preview-pdf__toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 14px;
  padding: 8px 10px;
  background: #f4f7fa;
  border: 1px solid #e4eaf1;
  border-radius: 10px;
}

.preview-pdf__indicator {
  color: #293e55;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.preview-pdf__zoom {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.preview-pdf__zoom-value {
  min-width: 46px;
  color: #293e55;
  font-size: 12px;
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.preview-pdf__rendering {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-left: auto;
  color: #627187;
  font-size: 12px;
}

.preview-pdf__stage {
  display: flex;
  align-items: flex-start;
  justify-content: center;
  max-height: 68vh;
  min-height: 260px;
  padding: 16px;
  overflow: auto;
  background: #eef2f6;
  border-radius: 12px;
}

.preview-pdf__canvas {
  display: block;
  flex: none;
  background: #ffffff;
  border-radius: 2px;
  box-shadow: 0 4px 18px rgba(16, 35, 63, 0.14);
}

.preview-pdf__error {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  margin: auto;
  color: #b45309;
  font-size: 13px;
  text-align: center;
}

.preview-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 16px;
}

.preview-footer__tip {
  color: #7a8999;
  font-size: 12px;
  text-align: left;
}

.preview-footer__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: flex-end;
  margin-left: auto;
}
</style>
