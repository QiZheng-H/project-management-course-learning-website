import { downloadBlob, request } from '@/utils/request'
import type {
  ResourceData,
  ResourceDeleteData,
  ResourcePage,
  ResourcePolicy,
  ResourcePreviewData,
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

/** 查询预览状态（无副作用；Markdown 恒为 READY）。 */
export function getResourcePreviewApi(resourceId: number): Promise<ResourcePreviewData> {
  return request<ResourcePreviewData>({ url: `/resources/${resourceId}/preview`, method: 'GET' })
}

/** 发起或加入预览转换（单飞）；后端可能返回 200（已就绪/失败/ Markdown）或 202（排队中/转换中）。 */
export function startResourcePreviewApi(resourceId: number): Promise<ResourcePreviewData> {
  return request<ResourcePreviewData>({
    url: `/resources/${resourceId}/preview`,
    method: 'POST',
    timeout: 30000,
  })
}

/**
 * 取预览内容：Markdown 返回原文，docx/pptx 返回转换后的 PDF。
 * 失败（如 409 PREVIEW_NOT_READY / PREVIEW_FAILED）由响应拦截器按 HTTP 状态回退提示。
 */
export function getResourcePreviewContentApi(resourceId: number): Promise<Blob> {
  return downloadBlob({
    url: `/resources/${resourceId}/preview/content`,
    method: 'GET',
    timeout: 120000,
  })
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
