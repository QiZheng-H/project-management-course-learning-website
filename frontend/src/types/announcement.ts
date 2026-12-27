import type { PageResponse } from '@/types/api'

export type AnnouncementStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'

export interface AnnouncementData {
  id: number
  courseId: number
  title: string
  content: string
  status: AnnouncementStatus
  pinned: boolean
  publishedAt: string | null
  createdBy: number | null
  createdAt: string
  updatedAt: string
}

export interface AnnouncementCreatePayload {
  courseId: number
  title: string
  content: string
  status?: AnnouncementStatus
  pinned?: boolean
}

export interface AnnouncementUpdatePayload {
  title: string
  content: string
  status: AnnouncementStatus
  pinned: boolean
}

export interface AnnouncementDeleteData {
  announcementId: number
  deleted: boolean
}

export type AnnouncementPage = PageResponse<AnnouncementData>
