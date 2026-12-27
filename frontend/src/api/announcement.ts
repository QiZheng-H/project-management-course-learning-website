import { request } from '@/utils/request'
import type {
  AnnouncementCreatePayload,
  AnnouncementData,
  AnnouncementDeleteData,
  AnnouncementPage,
  AnnouncementStatus,
  AnnouncementUpdatePayload,
} from '@/types/announcement'

export function listAnnouncementsApi(params: {
  courseId: number
  status?: AnnouncementStatus
  page?: number
  size?: number
}): Promise<AnnouncementPage> {
  return request<AnnouncementPage>({ url: '/announcements', method: 'GET', params })
}

export function getAnnouncementApi(announcementId: number): Promise<AnnouncementData> {
  return request<AnnouncementData>({ url: `/announcements/${announcementId}`, method: 'GET' })
}

export function createAnnouncementApi(payload: AnnouncementCreatePayload): Promise<AnnouncementData> {
  return request<AnnouncementData>({ url: '/announcements', method: 'POST', data: payload })
}

export function updateAnnouncementApi(
  announcementId: number,
  payload: AnnouncementUpdatePayload,
): Promise<AnnouncementData> {
  return request<AnnouncementData>({
    url: `/announcements/${announcementId}`,
    method: 'PUT',
    data: payload,
  })
}

export function pinAnnouncementApi(
  announcementId: number,
  pinned: boolean,
): Promise<AnnouncementData> {
  return request<AnnouncementData>({
    url: `/announcements/${announcementId}/pin`,
    method: 'PATCH',
    data: { pinned },
  })
}

export function deleteAnnouncementApi(announcementId: number): Promise<AnnouncementDeleteData> {
  return request<AnnouncementDeleteData>({
    url: `/announcements/${announcementId}`,
    method: 'DELETE',
  })
}
