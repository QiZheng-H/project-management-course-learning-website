import { request } from '@/utils/request'
import type {
  MessageCreatePayload,
  MessageData,
  MessageDeleteData,
  MessagePage,
} from '@/types/message'

export function listMessagesApi(params: {
  courseId: number
  page?: number
  size?: number
}): Promise<MessagePage> {
  return request<MessagePage>({ url: '/messages', method: 'GET', params })
}

export function createMessageApi(payload: MessageCreatePayload): Promise<MessageData> {
  return request<MessageData>({ url: '/messages', method: 'POST', data: payload })
}

export function deleteMessageApi(messageId: number): Promise<MessageDeleteData> {
  return request<MessageDeleteData>({ url: `/messages/${messageId}`, method: 'DELETE' })
}
