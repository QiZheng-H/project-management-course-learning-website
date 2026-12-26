import { markRaw, type Component } from 'vue'
import { EditPen, Reading, Setting } from '@element-plus/icons-vue'
import type { RoleCode } from '@/types/auth'

export interface WorkbenchConfig {
  roleLabel: string
  eyebrow: string
  headline: string
  summary: string
  icon: Component
  nextSteps: string[]
}

export const roleConfigs: Record<RoleCode, WorkbenchConfig> = {
  STUDENT: {
    roleLabel: '学员',
    eyebrow: 'STUDENT WORKSPACE',
    headline: '学员工作台',
    summary: '从这里走进课程、完成在线小测验，并在教师确认发布后查看自己的小测成绩。',
    icon: markRaw(Reading),
    nextSteps: [
      '浏览已发布课程，了解课程介绍、章节内容与教学团队',
      '选课并进入课程学习空间',
      '参加在线小测验，查询教师确认发布后的小测成绩',
    ],
  },
  TEACHER: {
    roleLabel: '教师',
    eyebrow: 'TEACHER WORKSPACE',
    headline: '教师工作台',
    summary: '围绕所授课程维护教学内容与题库，按比例组卷，批改简答题并确认发布小测成绩。',
    icon: markRaw(EditPen),
    nextSteps: [
      '编辑所授课程介绍、章节内容与教学团队',
      '维护题库、按模板批量导入，并按比例约束组卷',
      '批改简答题，确认发布在线小测成绩',
    ],
  },
  ADMIN: {
    roleLabel: '管理员',
    eyebrow: 'ADMIN WORKSPACE',
    headline: '管理员工作台',
    summary: '管理平台全部课程、题库、测验与成绩数据，保障教学过程与权限范围符合平台规则。',
    icon: markRaw(Setting),
    nextSteps: [
      '管理全部课程、章节与教学团队，无需逐门额外授权',
      '管理全部题库、试卷、测验、批阅与成绩发布',
      '按确认范围查看审计与运行信息',
    ],
  },
}
