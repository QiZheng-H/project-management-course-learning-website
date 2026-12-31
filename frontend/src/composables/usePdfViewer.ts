import { nextTick, onBeforeUnmount, ref, shallowRef, type Ref } from 'vue'
import type { PDFDocumentProxy, RenderTask } from 'pdfjs-dist'

export const MIN_PDF_ZOOM = 0.5
export const MAX_PDF_ZOOM = 2.5
export const PDF_ZOOM_STEP = 0.25

const FALLBACK_PAGE_WIDTH = 720

/**
 * pdfjs-dist 按页渲染封装：加载 PDF、上一页/下一页、缩放、取消过期渲染并在关闭时释放文档。
 * 画布与舞台由调用方提供；每次渲染前取消上一次任务，避免快速翻页/缩放产生竞态覆盖。
 */
export function usePdfViewer(
  canvasRef: Ref<HTMLCanvasElement | null>,
  stageRef: Ref<HTMLElement | null>,
) {
  const pdfDoc = shallowRef<PDFDocumentProxy | null>(null)
  const pageCount = ref(0)
  const currentPage = ref(1)
  const zoom = ref(1)
  const rendering = ref(false)
  const renderError = ref('')

  let renderTask: RenderTask | null = null
  let renderSeq = 0
  let sessionSeq = 0

  function cancelRender(): void {
    if (renderTask) {
      try {
        renderTask.cancel()
      } catch {
        // 取消失败不影响后续渲染。
      }
      renderTask = null
    }
  }

  function isCancelledError(error: unknown): boolean {
    return (
      typeof error === 'object' &&
      error !== null &&
      (error as { name?: string }).name === 'RenderingCancelledException'
    )
  }

  function basePageWidth(): number {
    const stageWidth = stageRef.value?.clientWidth ?? 0
    if (stageWidth > 0) {
      return Math.max(280, Math.min(stageWidth - 32, 1000))
    }
    return FALLBACK_PAGE_WIDTH
  }

  async function render(): Promise<void> {
    const pdf = pdfDoc.value
    const canvas = canvasRef.value
    if (!pdf || !canvas) return

    const mySession = sessionSeq
    const myRender = ++renderSeq
    cancelRender()
    rendering.value = true
    renderError.value = ''

    try {
      const page = await pdf.getPage(currentPage.value)
      if (mySession !== sessionSeq || myRender !== renderSeq) return

      const unscaled = page.getViewport({ scale: 1 })
      const fitScale = basePageWidth() / unscaled.width
      const viewport = page.getViewport({ scale: fitScale * zoom.value })
      const outputScale = Math.min(Math.max(window.devicePixelRatio || 1, 1), 2)

      canvas.width = Math.max(1, Math.floor(viewport.width * outputScale))
      canvas.height = Math.max(1, Math.floor(viewport.height * outputScale))
      canvas.style.width = `${Math.floor(viewport.width)}px`
      canvas.style.height = `${Math.floor(viewport.height)}px`

      const context = canvas.getContext('2d')
      if (!context) {
        throw new Error('无法创建 canvas 2d 上下文')
      }
      context.setTransform(1, 0, 0, 1, 0, 0)
      context.clearRect(0, 0, canvas.width, canvas.height)

      const task = page.render({
        canvasContext: context,
        viewport,
        transform: outputScale !== 1 ? [outputScale, 0, 0, outputScale, 0, 0] : undefined,
      })
      renderTask = task
      await task.promise

      if (mySession === sessionSeq && myRender === renderSeq) {
        rendering.value = false
      }
    } catch (error) {
      if (mySession !== sessionSeq || myRender !== renderSeq) return
      if (isCancelledError(error)) return
      renderError.value = 'PDF 页面渲染失败，请重试或下载原文件查看。'
      rendering.value = false
    } finally {
      if (myRender === renderSeq) {
        renderTask = null
      }
    }
  }

  async function loadPdf(data: Uint8Array): Promise<void> {
    const mySession = ++sessionSeq
    cancelRender()
    rendering.value = false
    renderError.value = ''
    const previous = pdfDoc.value
    pdfDoc.value = null
    pageCount.value = 0
    currentPage.value = 1
    zoom.value = 1
    if (previous) {
      try {
        await previous.destroy()
      } catch {
        // 忽略旧文档释放失败。
      }
    }
    if (mySession !== sessionSeq) return

    const pdfjs = await import('pdfjs-dist')
    const workerModule = await import('pdfjs-dist/build/pdf.worker.min.mjs?url')
    pdfjs.GlobalWorkerOptions.workerSrc = workerModule.default
    if (mySession !== sessionSeq) return

    const loadingTask = pdfjs.getDocument({
      data,
      isEvalSupported: false,
      useSystemFonts: true,
    })
    const pdf = await loadingTask.promise
    if (mySession !== sessionSeq) {
      try {
        await pdf.destroy()
      } catch {
        // 忽略过期文档释放失败。
      }
      return
    }

    pdfDoc.value = pdf
    pageCount.value = pdf.numPages
    currentPage.value = 1
    zoom.value = 1
    await nextTick()
    if (mySession !== sessionSeq) return
    await render()
  }

  async function resetViewer(): Promise<void> {
    sessionSeq += 1
    cancelRender()
    rendering.value = false
    renderError.value = ''
    pageCount.value = 0
    currentPage.value = 1
    zoom.value = 1
    const previous = pdfDoc.value
    pdfDoc.value = null
    if (previous) {
      try {
        await previous.destroy()
      } catch {
        // 忽略关闭时文档释放失败。
      }
    }
  }

  async function goToPage(target: number): Promise<void> {
    if (!pdfDoc.value) return
    const next = Math.min(Math.max(target, 1), pageCount.value)
    if (next === currentPage.value) return
    currentPage.value = next
    await render()
  }

  async function prevPage(): Promise<void> {
    await goToPage(currentPage.value - 1)
  }

  async function nextPage(): Promise<void> {
    await goToPage(currentPage.value + 1)
  }

  async function applyZoom(next: number): Promise<void> {
    if (!pdfDoc.value) return
    const clamped = Math.min(MAX_PDF_ZOOM, Math.max(MIN_PDF_ZOOM, next))
    const rounded = Math.round(clamped * 100) / 100
    if (rounded === zoom.value) return
    zoom.value = rounded
    await render()
  }

  async function zoomIn(): Promise<void> {
    await applyZoom(zoom.value + PDF_ZOOM_STEP)
  }

  async function zoomOut(): Promise<void> {
    await applyZoom(zoom.value - PDF_ZOOM_STEP)
  }

  onBeforeUnmount(() => {
    void resetViewer()
  })

  return {
    pdfDoc,
    pageCount,
    currentPage,
    zoom,
    rendering,
    renderError,
    loadPdf,
    resetViewer,
    render,
    prevPage,
    nextPage,
    zoomIn,
    zoomOut,
  }
}
