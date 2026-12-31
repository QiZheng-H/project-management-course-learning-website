import type { PageResponse } from '@/types/api'

export type CourseStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'
export type ChapterStatus = 'DRAFT' | 'PUBLISHED'
export type TeachingTeamRole = 'LEAD_TEACHER' | 'TEACHER' | 'ASSISTANT'

export interface CourseSummary {
  id: number
  courseCode: string
  title: string
  summary: string | null
  status: CourseStatus
  createdAt: string
  updatedAt: string
}

export interface CourseChapter {
  id: number
  courseId: number
  parentId: number | null
  title: string
  content: string | null
  sortOrder: number
  status: ChapterStatus
  createdAt: string
  updatedAt: string
}

export interface TeachingTeamMember {
  userId: number
  username: string
  displayName: string
  teamRole: TeachingTeamRole
}

export interface CourseDetail extends CourseSummary {
  description: string | null
  chapters: CourseChapter[]
  teachingTeam: TeachingTeamMember[]
}

export interface CourseCreatePayload {
  courseCode: string
  title: string
  summary?: string | null
  description?: string | null
}

export interface CourseUpdatePayload {
  title: string
  summary: string | null
  description: string | null
  status: CourseStatus
}

export interface ChapterUpsertPayload {
  parentId: number | null
  title: string
  content: string | null
  sortOrder: number
  status: ChapterStatus
}

export interface TeachingTeamMemberInput {
  userId: number
  teamRole: TeachingTeamRole
}

export interface TeachingTeamData {
  courseId: number
  members: TeachingTeamMember[]
}

export interface EnrollmentData {
  id: number
  courseId: number
  studentId: number
  enrolledAt: string
  course: CourseSummary
}

export interface ChapterDeleteData {
  chapterId: number
  deleted: boolean
}

export type CoursePage = PageResponse<CourseSummary>
export type EnrollmentPage = PageResponse<EnrollmentData>
