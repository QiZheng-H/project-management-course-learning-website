import { computed, type ComputedRef } from 'vue'

/**
 * 业务视图的复用身份：教师端与管理端共用同一套课程/题库/测验/成绩视图。
 * 视图内只根据 mode 切换角色语义、返回入口与跳转路由，业务接口完全一致（后端按登录角色裁剪数据范围）。
 */
export type RoleViewMode = 'teacher' | 'admin'

export interface RoleViewContext {
  mode: RoleViewMode
  isAdmin: boolean
  roleLabel: '教师' | '管理员'
  workspaceLabel: '教师工作台' | '管理员工作台'
  backTo: '/teacher' | '/admin'
  courseRouteName: 'teacher-courses' | 'admin-courses'
  questionRouteName: 'teacher-question-bank' | 'admin-question-bank'
  examRouteName: 'teacher-exams' | 'admin-exams'
  gradeRouteName: 'teacher-grades' | 'admin-grades'
}

export const roleViewContexts: Record<RoleViewMode, RoleViewContext> = {
  teacher: {
    mode: 'teacher',
    isAdmin: false,
    roleLabel: '教师',
    workspaceLabel: '教师工作台',
    backTo: '/teacher',
    courseRouteName: 'teacher-courses',
    questionRouteName: 'teacher-question-bank',
    examRouteName: 'teacher-exams',
    gradeRouteName: 'teacher-grades',
  },
  admin: {
    mode: 'admin',
    isAdmin: true,
    roleLabel: '管理员',
    workspaceLabel: '管理员工作台',
    backTo: '/admin',
    courseRouteName: 'admin-courses',
    questionRouteName: 'admin-question-bank',
    examRouteName: 'admin-exams',
    gradeRouteName: 'admin-grades',
  },
}

export function getRoleViewContext(mode?: RoleViewMode): RoleViewContext {
  return roleViewContexts[mode ?? 'teacher']
}

/** 视图内通过 `const roleView = useRoleView(() => props.mode)` 获取当前身份上下文。 */
export function useRoleView(mode: () => RoleViewMode | undefined): ComputedRef<RoleViewContext> {
  return computed(() => getRoleViewContext(mode()))
}
