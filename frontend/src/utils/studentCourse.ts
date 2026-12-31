import { listCoursesApi, listMyEnrollmentsApi } from '@/api/course'
import type {
  CourseStatus,
  CourseSummary,
  EnrollmentData,
  TeachingTeamRole,
} from '@/types/course'
import { ApiError } from '@/utils/request'

/** 后端课程/选课列表接口的单页上限。 */
const MAX_PAGE_SIZE = 100
/** 需要扫描全部分页时的页数保护，避免异常 total 造成无限请求。 */
const MAX_SCAN_PAGES = 100

export type TagType = 'primary' | 'success' | 'info' | 'warning' | 'danger'

/**
 * 解析路由中的课程编号。
 * 只接受规范的正整数（无前导 0、无小数、无符号），且必须落在 JS 安全整数范围内。
 */
export function parseCourseId(raw: unknown): number | null {
  if (typeof raw !== 'string' || !/^[1-9]\d*$/.test(raw)) {
    return null
  }
  const value = Number(raw)
  return Number.isSafeInteger(value) && value > 0 ? value : null
}

/** 将后端返回的时间格式化为本地时间；空值或无法解析时给出可读占位。 */
export function formatDateTime(value: string | null | undefined): string {
  if (!value) return '—'
  // 兼容 "yyyy-MM-dd HH:mm:ss" 格式，避免部分浏览器解析失败。
  const normalized = value.includes(' ') && !value.includes('T') ? value.replace(' ', 'T') : value
  const date = new Date(normalized)
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleString('zh-CN', { hour12: false })
}

export function courseStatusLabel(status: CourseStatus): string {
  switch (status) {
    case 'PUBLISHED':
      return '已发布'
    case 'ARCHIVED':
      return '已归档'
    case 'DRAFT':
      return '草稿'
    default:
      return status
  }
}

export function courseStatusTagType(status: CourseStatus): TagType {
  switch (status) {
    case 'PUBLISHED':
      return 'success'
    case 'ARCHIVED':
      return 'info'
    case 'DRAFT':
      return 'warning'
    default:
      return 'info'
  }
}

export function teachingRoleLabel(role: TeachingTeamRole): string {
  switch (role) {
    case 'LEAD_TEACHER':
      return '课程负责人'
    case 'TEACHER':
      return '授课教师'
    case 'ASSISTANT':
      return '助教'
    default:
      return role
  }
}

export function teachingRoleTagType(role: TeachingTeamRole): TagType {
  switch (role) {
    case 'LEAD_TEACHER':
      return 'warning'
    case 'TEACHER':
      return 'primary'
    case 'ASSISTANT':
      return 'info'
    default:
      return 'info'
  }
}

/** 后端“资源不存在或不可见”统一返回 404 / 40401。 */
export function isNotFoundError(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 404 || error.code === 40401)
}

/** 重复选课等状态冲突返回 409 / 40901。 */
export function isConflictError(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 409 || error.code === 40901)
}

/**
 * 分页拉取当前学员的全部选课记录。
 * 用于课程列表的“已选”徽标与页签计数，不阻塞主列表加载。
 */
export async function fetchAllMyEnrollments(): Promise<EnrollmentData[]> {
  const all: EnrollmentData[] = []
  for (let page = 1; page <= MAX_SCAN_PAGES; page += 1) {
    const data = await listMyEnrollmentsApi({ page, size: MAX_PAGE_SIZE })
    all.push(...data.records)
    if (
      data.records.length === 0 ||
      data.records.length < MAX_PAGE_SIZE ||
      all.length >= data.total
    ) {
      break
    }
  }
  return all
}

/**
 * 查找当前学员对指定课程的选课记录。
 * 详情接口对未选课学员返回 404，因此选课状态需要借助选课列表确认，避免重复选课。
 */
export async function findMyEnrollment(courseId: number): Promise<EnrollmentData | null> {
  for (let page = 1; page <= MAX_SCAN_PAGES; page += 1) {
    const data = await listMyEnrollmentsApi({ page, size: MAX_PAGE_SIZE })
    const found = data.records.find((item) => item.courseId === courseId)
    if (found) return found
    if (
      data.records.length === 0 ||
      data.records.length < MAX_PAGE_SIZE ||
      page * MAX_PAGE_SIZE >= data.total
    ) {
      break
    }
  }
  return null
}

/**
 * 在“已发布课程”列表中查找课程摘要。
 * 学员未选课时无法读取详情，选课前预览只能回退到列表接口公开的字段。
 */
export async function findPublishedCourse(courseId: number): Promise<CourseSummary | null> {
  for (let page = 1; page <= MAX_SCAN_PAGES; page += 1) {
    const data = await listCoursesApi({ page, size: MAX_PAGE_SIZE })
    const found = data.records.find((item) => item.id === courseId)
    if (found) return found
    if (
      data.records.length === 0 ||
      data.records.length < MAX_PAGE_SIZE ||
      page * MAX_PAGE_SIZE >= data.total
    ) {
      break
    }
  }
  return null
}
