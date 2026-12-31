import { request } from '@/utils/request'
import type {
  ChapterDeleteData,
  ChapterUpsertPayload,
  CourseChapter,
  CourseCreatePayload,
  CourseDetail,
  CoursePage,
  CourseSummary,
  CourseUpdatePayload,
  EnrollmentData,
  EnrollmentPage,
  TeachingTeamData,
  TeachingTeamMemberInput,
} from '@/types/course'

export function listCoursesApi(
  params: { keyword?: string; page?: number; size?: number } = {},
): Promise<CoursePage> {
  return request<CoursePage>({ url: '/courses', method: 'GET', params })
}

export function getCourseApi(courseId: number): Promise<CourseDetail> {
  return request<CourseDetail>({ url: `/courses/${courseId}`, method: 'GET' })
}

export function createCourseApi(payload: CourseCreatePayload): Promise<CourseDetail> {
  return request<CourseDetail>({ url: '/courses', method: 'POST', data: payload })
}

export function updateCourseApi(
  courseId: number,
  payload: CourseUpdatePayload,
): Promise<CourseDetail> {
  return request<CourseDetail>({ url: `/courses/${courseId}`, method: 'PUT', data: payload })
}

export function createChapterApi(
  courseId: number,
  payload: ChapterUpsertPayload,
): Promise<CourseChapter> {
  return request<CourseChapter>({
    url: `/courses/${courseId}/chapters`,
    method: 'POST',
    data: payload,
  })
}

export function updateChapterApi(
  courseId: number,
  chapterId: number,
  payload: ChapterUpsertPayload,
): Promise<CourseChapter> {
  return request<CourseChapter>({
    url: `/courses/${courseId}/chapters/${chapterId}`,
    method: 'PUT',
    data: payload,
  })
}

export function deleteChapterApi(
  courseId: number,
  chapterId: number,
): Promise<ChapterDeleteData> {
  return request<ChapterDeleteData>({
    url: `/courses/${courseId}/chapters/${chapterId}`,
    method: 'DELETE',
  })
}

export function updateTeachingTeamApi(
  courseId: number,
  members: TeachingTeamMemberInput[],
): Promise<TeachingTeamData> {
  return request<TeachingTeamData>({
    url: `/courses/${courseId}/teaching-team`,
    method: 'PUT',
    data: { members },
  })
}

export function createEnrollmentApi(courseId: number): Promise<EnrollmentData> {
  return request<EnrollmentData>({
    url: '/enrollments',
    method: 'POST',
    data: { courseId },
  })
}

export function listMyEnrollmentsApi(
  params: { page?: number; size?: number } = {},
): Promise<EnrollmentPage> {
  return request<EnrollmentPage>({ url: '/enrollments/me', method: 'GET', params })
}

export type { CourseSummary }
