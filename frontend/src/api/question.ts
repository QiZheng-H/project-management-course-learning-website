import { request } from '@/utils/request'
import type {
  PaperAssemblePayload,
  PaperData,
  QuestionCreatePayload,
  QuestionData,
  QuestionImportResult,
  QuestionPage,
  QuestionType,
  QuestionUpdatePayload,
} from '@/types/question'

export function listQuestionsApi(params: {
  courseId: number
  questionType?: QuestionType
  keyword?: string
  page?: number
  size?: number
}): Promise<QuestionPage> {
  return request<QuestionPage>({ url: '/questions', method: 'GET', params })
}

export function createQuestionApi(payload: QuestionCreatePayload): Promise<QuestionData> {
  return request<QuestionData>({ url: '/questions', method: 'POST', data: payload })
}

export function updateQuestionApi(
  questionId: number,
  payload: QuestionUpdatePayload,
): Promise<QuestionData> {
  return request<QuestionData>({ url: `/questions/${questionId}`, method: 'PUT', data: payload })
}

export function archiveQuestionApi(questionId: number): Promise<QuestionData> {
  return request<QuestionData>({ url: `/questions/${questionId}`, method: 'DELETE' })
}

export function importQuestionsApi(
  courseId: number,
  file: File,
): Promise<QuestionImportResult> {
  const data = new FormData()
  data.append('courseId', String(courseId))
  data.append('file', file)
  return request<QuestionImportResult>({
    url: '/questions/import',
    method: 'POST',
    data,
    timeout: 60000,
  })
}

export function assemblePaperApi(payload: PaperAssemblePayload): Promise<PaperData> {
  return request<PaperData>({ url: '/papers/assemble', method: 'POST', data: payload })
}

export function getPaperApi(paperId: number): Promise<PaperData> {
  return request<PaperData>({ url: `/papers/${paperId}`, method: 'GET' })
}
