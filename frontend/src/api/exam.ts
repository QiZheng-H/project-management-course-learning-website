import { request } from '@/utils/request'
import type {
  AttemptData,
  AttemptReviewData,
  AttemptSubmitResult,
  AttemptSummaryPage,
  ExamData,
  ExamPage,
  ExamStatus,
  GradePage,
  GradeStatus,
  PublishGradesResult,
  ShortAnswerGradeResult,
} from '@/types/exam'

export function listExamsApi(params: {
  courseId?: number
  status?: ExamStatus
  page?: number
  size?: number
} = {}): Promise<ExamPage> {
  return request<ExamPage>({ url: '/exams', method: 'GET', params })
}

export function createExamApi(payload: {
  courseId: number
  paperId: number
  title: string
  description?: string
  startAt?: string | null
  endAt?: string | null
  durationMinutes?: number | null
}): Promise<ExamData> {
  return request<ExamData>({ url: '/exams', method: 'POST', data: payload })
}

export function updateExamStatusApi(examId: number, status: 'ACTIVE' | 'CLOSED'): Promise<ExamData> {
  return request<ExamData>({ url: `/exams/${examId}/status`, method: 'PATCH', data: { status } })
}

export function startAttemptApi(examId: number): Promise<AttemptData> {
  return request<AttemptData>({ url: `/exams/${examId}/attempts`, method: 'POST' })
}

export function submitAttemptApi(
  attemptId: number,
  answers: Array<{
    paperQuestionId: number
    selectedOptionKeys?: string[]
    answerText?: string | null
  }>,
): Promise<AttemptSubmitResult> {
  return request<AttemptSubmitResult>({
    url: `/attempts/${attemptId}/submit`,
    method: 'POST',
    data: { answers },
  })
}

export function listExamAttemptsApi(
  examId: number,
  params: { gradeStatus?: GradeStatus; page?: number; size?: number } = {},
): Promise<AttemptSummaryPage> {
  return request<AttemptSummaryPage>({
    url: `/exams/${examId}/attempts`,
    method: 'GET',
    params,
  })
}

export function reviewAttemptApi(attemptId: number): Promise<AttemptReviewData> {
  return request<AttemptReviewData>({
    url: `/attempts/${attemptId}/review`,
    method: 'GET',
  })
}

export function gradeShortAnswerApi(
  attemptId: number,
  answerId: number,
  payload: { score: number; comment?: string | null; reason?: string | null },
): Promise<ShortAnswerGradeResult> {
  return request<ShortAnswerGradeResult>({
    url: `/attempts/${attemptId}/answers/${answerId}/grade`,
    method: 'PUT',
    data: payload,
  })
}

export function publishGradesApi(
  examId: number,
  payload: { attemptIds?: number[] | null; reason?: string | null } = {},
): Promise<PublishGradesResult> {
  return request<PublishGradesResult>({
    url: `/exams/${examId}/grades/publish`,
    method: 'POST',
    data: payload,
  })
}

export function listMyGradesApi(params: { page?: number; size?: number } = {}): Promise<GradePage> {
  return request<GradePage>({ url: '/grades/me', method: 'GET', params })
}
