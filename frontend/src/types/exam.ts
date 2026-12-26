import type { PageResponse } from '@/types/api'

export type QuestionType = 'CHOICE' | 'SHORT_ANSWER'
export type QuestionStatus = 'ACTIVE' | 'ARCHIVED'
export type ExamStatus = 'DRAFT' | 'ACTIVE' | 'CLOSED'
export type GradeStatus = 'PENDING_REVIEW' | 'PENDING_PUBLISH' | 'PUBLISHED'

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
  choiceMode: 'SINGLE' | 'MULTIPLE' | null
  stem: string
  referenceAnswer: string | null
  defaultScore: number
  analysis: string | null
  status: QuestionStatus
  options: QuestionOptionData[]
  createdAt: string
  updatedAt: string
}

export interface ExamData {
  id: number
  courseId: number
  paperId: number
  title: string
  description: string | null
  startAt: string | null
  endAt: string | null
  durationMinutes: number | null
  status: ExamStatus
  fullScore: number
  questionCount: number
  createdAt: string
  updatedAt: string
}

export interface StudentQuestionOption {
  optionKey: string
  optionText: string
}

export interface StudentQuestionData {
  paperQuestionId: number
  questionType: QuestionType
  choiceMode: 'SINGLE' | 'MULTIPLE' | null
  stem: string
  score: number
  options: StudentQuestionOption[]
}

export interface AttemptData {
  id: number
  examId: number
  examTitle: string
  status: 'IN_PROGRESS' | 'SUBMITTED'
  startedAt: string
  submittedAt: string | null
  durationMinutes: number | null
  endAt: string | null
  questions: StudentQuestionData[]
}

export interface AttemptSubmitResult {
  attemptId: number
  status: 'SUBMITTED'
  submittedAt: string
}

export interface AttemptSummary {
  attemptId: number
  examId: number
  studentId: number
  studentUsername: string
  studentDisplayName: string
  submittedAt: string
  gradeStatus: GradeStatus
  objectiveScore: number
  subjectiveScore: number | null
  totalScore: number | null
  publishedAt: string | null
}

export interface ReviewAnswerData {
  answerId: number
  paperQuestionId: number
  questionType: QuestionType
  choiceMode: 'SINGLE' | 'MULTIPLE' | null
  stem: string
  fullScore: number
  options: Array<{ optionKey: string; optionText: string; isCorrect: boolean; sortOrder: number }>
  selectedOptionKeys: string[] | null
  answerText: string | null
  isCorrect: boolean | null
  referenceAnswer: string | null
  gradingStatus: 'AUTO_GRADED' | 'PENDING_REVIEW' | 'MANUALLY_GRADED'
  awardedScore: number | null
  teacherComment: string | null
  gradedBy: number | null
  gradedAt: string | null
}

export interface AttemptReviewData {
  attemptId: number
  examId: number
  examTitle: string
  studentId: number
  studentUsername: string
  studentDisplayName: string
  startedAt: string
  submittedAt: string
  gradeStatus: GradeStatus
  objectiveScore: number
  subjectiveScore: number | null
  totalScore: number | null
  fullScore: number
  publishedAt: string | null
  publishedBy: number | null
  answers: ReviewAnswerData[]
}

export interface ShortAnswerGradeResult {
  attemptId: number
  answerId: number
  awardedScore: number
  gradingStatus: 'MANUALLY_GRADED'
  gradeStatus: GradeStatus
  objectiveScore: number
  subjectiveScore: number | null
  totalScore: number | null
}

export interface PublishGradesResult {
  examId: number
  publishedCount: number
  publishedAttemptIds: number[]
  publishedAt: string
}

export interface StudentGradeData {
  gradeId: number
  attemptId: number
  examId: number
  examTitle: string
  courseId: number
  courseTitle: string | null
  objectiveScore: number
  subjectiveScore: number
  totalScore: number
  fullScore: number
  status: 'PUBLISHED'
  publishedAt: string
}

export type ExamPage = PageResponse<ExamData>
export type AttemptSummaryPage = PageResponse<AttemptSummary>
export type GradePage = PageResponse<StudentGradeData>
export type QuestionPage = PageResponse<QuestionData>
