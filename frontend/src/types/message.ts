import type { PageResponse } from '@/types/api'

/**
 * 课程留言（1.3.2 / 1.1.6 留言板）。
 * 列表顶层为主留言，replies 为其一层回复（按发表时间升序）；回复项的 replies 恒为空数组。
 */
export interface MessageData {
  id: number
  courseId: number
  authorId: number
  authorDisplayName: string
  content: string
  parentId: number | null
  createdAt: string
  replies: MessageData[]
}

export interface MessageCreatePayload {
  courseId: number
  /** 可选；非空时回复同课程的一条主留言，仅支持一层回复 */
  parentId?: number | null
  /** 去首尾空白后 1–1000 字符 */
  content: string
}

export interface MessageDeleteData {
  messageId: number
  deleted: boolean
}

export type MessagePage = PageResponse<MessageData>
