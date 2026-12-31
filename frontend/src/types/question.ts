import type { PageResponse } from '@/types/api'

export type QuestionType = 'CHOICE' | 'SHORT_ANSWER'
export type ChoiceMode = 'SINGLE' | 'MULTIPLE'
export type QuestionStatus = 'ACTIVE' | 'ARCHIVED'
export type PaperRatioMetric = 'QUESTION_COUNT' | 'SCORE'

export interface QuestionOptionData {
  id: number
  optionKey: string
  optionText: string
  isCorrect: boolean
  sortOrder: number
}

export interface QuestionData {
  id: number
  courseId: number
  importBatchId: number | null
  sourceRowNumber: number | null
  questionType: QuestionType
  choiceMode: ChoiceMode | null
  stem: string
  referenceAnswer: string | null
  defaultScore: number
  analysis: string | null
  status: QuestionStatus
  options: QuestionOptionData[]
  createdAt: string
  updatedAt: string
}

export interface QuestionOptionInput {
  optionKey: string
  optionText: string
  isCorrect: boolean
  sortOrder: number
}

export interface QuestionCreatePayload {
  courseId: number
  questionType: QuestionType
  choiceMode: ChoiceMode | null
  stem: string
  referenceAnswer: string | null
  defaultScore: number
  analysis: string | null
  options: QuestionOptionInput[] | null
}

export type QuestionUpdatePayload = Omit<QuestionCreatePayload, 'courseId'>

export interface QuestionImportError {
  rowNumber: number
  columnName: string | null
  errorMessage: string
  rawValue: string | null
}

export interface QuestionImportResult {
  batchId: number
  courseId: number
  fileName: string
  status: 'COMPLETED' | 'PARTIAL' | 'FAILED'
  totalRows: number
  successRows: number
  failedRows: number
  errors: QuestionImportError[]
  submittedAt: string
  completedAt: string
}

export interface PaperRatioRuleInput {
  metric: PaperRatioMetric
  questionType: QuestionType
  targetRatio: number
}

export interface PaperAssemblePayload {
  courseId: number
  title: string
  description?: string | null
  totalQuestionCount: number
  totalScore: number
  ratioRules: PaperRatioRuleInput[]
}

export interface PaperRatioRuleData {
  metric: PaperRatioMetric
  questionType: QuestionType
  targetRatio: number
  actualRatio: number
  satisfied: boolean
}

export interface PaperQuestionOptionSnapshot {
  optionKey: string
  optionText: string
  isCorrect: boolean
  sortOrder: number
}

export interface PaperQuestionData {
  id: number
  questionId: number
  questionType: QuestionType
  choiceMode: ChoiceMode | null
  stem: string
  referenceAnswer: string | null
  options: PaperQuestionOptionSnapshot[]
  score: number
  sortOrder: number
}

export interface PaperData {
  id: number
  courseId: number
  title: string
  description: string | null
  totalScore: number
  status: 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'
  questionCount: number
  ratioRules: PaperRatioRuleData[]
  questions: PaperQuestionData[]
  createdBy: number | null
  createdAt: string
  updatedAt: string
}

export type QuestionPage = PageResponse<QuestionData>
