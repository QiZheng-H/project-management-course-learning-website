import { downloadBlob, request } from '@/utils/request'
import type {
  ResourceData,
  ResourceDeleteData,
  ResourcePage,
  ResourcePolicy,
  ResourceStatus,
  ResourceUpdatePayload,
  ResourceUploadData,
  ResourceUploadInitPayload,
} from '@/types/resource'

export function getResourcePolicyApi(): Promise<ResourcePolicy> {
  return request<ResourcePolicy>({ url: '/resources/policy', method: 'GET' })
}

export function listResourcesApi(params: {
  courseId: number
  keyword?: string
  status?: ResourceStatus
  page?: number
  size?: number
}): Promise<ResourcePage> {
  return request<ResourcePage>({ url: '/resources', method: 'GET', params })
}

export function getResourceApi(resourceId: number): Promise<ResourceData> {
  return request<ResourceData>({ url: `/resources/${resourceId}`, method: 'GET' })
}

export function updateResourceApi(
  resourceId: number,
  payload: ResourceUpdatePayload,
): Promise<ResourceData> {
  return request<ResourceData>({ url: `/resources/${resourceId}`, method: 'PUT', data: payload })
}

export function deleteResourceApi(resourceId: number): Promise<ResourceDeleteData> {
  return request<ResourceDeleteData>({ url: `/resources/${resourceId}`, method: 'DELETE' })
}

export function downloadResourceApi(resourceId: number): Promise<Blob> {
  return downloadBlob({ url: `/resources/${resourceId}/download`, method: 'GET' })
}

export function initResourceUploadApi(payload: ResourceUploadInitPayload): Promise<ResourceUploadData> {
  return request<ResourceUploadData>({ url: '/resource-uploads', method: 'POST', data: payload })
}

export function getResourceUploadApi(uploadId: number): Promise<ResourceUploadData> {
  return request<ResourceUploadData>({ url: `/resource-uploads/${uploadId}`, method: 'GET' })
}

export function uploadResourcePartApi(
  uploadId: number,
  partNumber: number,
  part: Blob,
): Promise<ResourceUploadData> {
  const data = new FormData()
  data.append('file', part, `part-${partNumber}.bin`)
  return request<ResourceUploadData>({
    url: `/resource-uploads/${uploadId}/parts/${partNumber}`,
    method: 'PUT',
    data,
    timeout: 60000,
  })
}

export function completeResourceUploadApi(uploadId: number): Promise<ResourceUploadData> {
  return request<ResourceUploadData>({
    url: `/resource-uploads/${uploadId}/complete`,
    method: 'POST',
    timeout: 60000,
  })
}

export function cancelResourceUploadApi(uploadId: number): Promise<ResourceUploadData> {
  return request<ResourceUploadData>({
    url: `/resource-uploads/${uploadId}`,
    method: 'DELETE',
  })
}
