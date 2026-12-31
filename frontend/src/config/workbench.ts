import { markRaw, type Component } from 'vue'
import { EditPen, Reading, Setting } from '@element-plus/icons-vue'
import type { RoleCode } from '@/types/auth'

export interface WorkbenchConfig {
  roleLabel: string
  eyebrow: string
  headline: string
  summary: string
  icon: Component
  nextSteps: WorkbenchCapability[]
}

export interface WorkbenchCapability {
  text: string
  status: 'available' | 'pending'
}

export const roleConfigs: Record<RoleCode, WorkbenchConfig> = {
  STUDENT: {
    roleLabel: '学员',
    eyebrow: 'STUDENT WORKSPACE',
    headline: '学员工作台',
    summary: '从这里走进课程、完成在线小测验，并在教师确认发布后查看自己的小测成绩。',
    icon: markRaw(Reading),
    nextSteps: [
      { text: '浏览已发布课程，查看课程介绍、章节内容与教学团队', status: 'available' },
      { text: '选课并进入课程学习空间', status: 'available' },
      { text: '参加在线小测验，查询教师确认发布后的小测成绩', status: 'available' },
    ],
  },
  TEACHER: {
    roleLabel: '教师',
    eyebrow: 'TEACHER WORKSPACE',
    headline: '教师工作台',
    summary: '围绕所授课程维护教学内容与题库，按比例组卷，批改简答题并确认发布小测成绩。',
    icon: markRaw(EditPen),
    nextSteps: [
      { text: '编辑所授课程介绍、章节内容与教学团队', status: 'available' },
      { text: '维护题库、按模板批量导入，并按比例约束组卷', status: 'available' },
      { text: '组织在线测验、批改简答题，确认发布并查询小测成绩', status: 'available' },
      { text: '上传、发布并维护课程资源，支持分片与断点续传', status: 'available' },
      { text: '发布、置顶、撤回并维护课程公告', status: 'available' },
      { text: '查看所授课程留言，管理并删除无效或不当留言', status: 'available' },
    ],
  },
  ADMIN: {
    roleLabel: '管理员',
    eyebrow: 'ADMIN WORKSPACE',
    headline: '管理员工作台',
    summary: '统一管理平台全部课程、题库、测验与成绩数据，保障教学过程与权限范围符合平台规则。',
    icon: markRaw(Setting),
    nextSteps: [
      { text: '管理全部课程、章节与教学团队，无需逐门额外授权', status: 'available' },
      { text: '管理全部课程的题库、批量导入与比例组卷', status: 'available' },
      { text: '组织全部课程在线测验，批阅简答题并确认发布成绩', status: 'available' },
      { text: '按课程只读查询全部小测成绩与批改、发布状态', status: 'available' },
    ],
  },
}
