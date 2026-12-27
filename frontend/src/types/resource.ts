import type { PageResponse } from '@/types/api'

export type ResourceStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'
export type ResourceUploadStatus = 'UPLOADING' | 'COMPLETED' | 'CANCELLED'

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
