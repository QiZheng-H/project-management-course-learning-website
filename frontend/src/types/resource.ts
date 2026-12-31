import type { PageResponse } from '@/types/api'

export type ResourceStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'
export type ResourceUploadStatus = 'UPLOADING' | 'COMPLETED' | 'CANCELLED'
export type PreviewRenderMode = 'MARKDOWN' | 'PDF'
export type PreviewStatus = 'NOT_STARTED' | 'QUEUED' | 'CONVERTING' | 'READY' | 'FAILED'
export type PreviewFailureCode =
  | 'PREVIEW_TIMEOUT'
  | 'PREVIEW_CONVERTER_FAILED'
  | 'PREVIEW_OUTPUT_INVALID'
  | 'PREVIEW_OUTPUT_UNAVAILABLE'
  | 'PREVIEW_CONVERTER_UNAVAILABLE'
  | 'PREVIEW_SOURCE_INVALID'

export interface ResourcePolicy {
  allowedExtensions: string[]
  maxFileSizeBytes: number
  chunkSizeBytes: number
}

export interface ResourceData {
  id: number
  courseId: number
  title: string
  description: string | null
  fileName: string
  extension: '.docx' | '.pptx' | '.md'
  mimeType: string
  fileSize: number
  sha256: string
  status: ResourceStatus
  createdBy: number | null
  createdAt: string
  updatedAt: string
}

export interface ResourceUpdatePayload {
  title: string
  description: string | null
  status: ResourceStatus
}

export interface ResourceDeleteData {
  resourceId: number
  deleted: boolean
}

/**
 * 资源在线预览描述（1.3.4）。
 * 异步转换失败以 status=FAILED 表达；errorCode/message 仅在 FAILED 时非空，且不含内部细节。
 */
export interface ResourcePreviewData {
  resourceId: number
  fileName: string
  extension: '.docx' | '.pptx' | '.md'
  renderMode: PreviewRenderMode
  status: PreviewStatus
  errorCode: PreviewFailureCode | null
  message: string | null
  retryable: boolean
}

export interface ResourceUploadInitPayload {
  courseId: number
  title: string
  description: string | null
  fileName: string
  fileSize: number
  sha256: string
}

export interface ResourceUploadData {
  uploadId: number
  courseId: number
  title: string
  description: string | null
  fileName: string
  extension: string
  fileSize: number
  sha256: string
  status: ResourceUploadStatus
  chunkSize: number
  totalParts: number
  uploadedParts: number[]
  uploadedBytes: number
  resourceId: number | null
  createdAt: string
  updatedAt: string
  finishedAt: string | null
}

export type ResourcePage = PageResponse<ResourceData>
