import { Collection, Document, EditPen, Finished, Memo, Tickets } from '@element-plus/icons-vue'
import type { RoleRouteModule } from './types'

export const teacherModule: RoleRouteModule = {
  id: 'teacher',
  owner: '黄琦铮',
  role: 'TEACHER',
  routes: [
    {
      path: '/teacher',
      name: 'teacher-workbench',
      component: () => import('@/views/teacher/TeacherWorkbenchView.vue'),
      meta: { requiresAuth: true, roles: ['TEACHER'], title: '教师工作台' },
    },
  ],
  menu: [
    {
      key: 'teacher-workbench',
      label: '工作台',
      order: 10,
      icon: EditPen,
      description: '查看当前登录身份与已开放能力',
      status: 'available',
      routeName: 'teacher-workbench',
    },
    {
      key: 'teacher-courses',
      label: '课程与教学团队',
      order: 20,
      icon: Collection,
      description: '编辑所授课程、章节内容与教学团队',
      status: 'pending-m1',
      plannedRouteName: 'teacher-courses',
    },
    {
      key: 'teacher-questions',
      label: '题库与组卷',
      order: 30,
      icon: Memo,
      description: '维护或批量导入题目，并按比例约束组卷',
      status: 'pending-m1',
      plannedRouteName: 'teacher-question-bank',
    },
    {
      key: 'teacher-exams',
      label: '测验与批阅',
      order: 40,
      icon: Document,
      description: '组织在线小测验并批改简答题',
      status: 'pending-m1',
      plannedRouteName: 'teacher-exams',
    },
    {
      key: 'teacher-grades',
      label: '成绩发布',
      order: 50,
      icon: Finished,
      description: '确认并发布在线小测成绩',
      status: 'pending-m1',
      plannedRouteName: 'teacher-grade-publish',
    },
    {
      key: 'teacher-grades-query',
      label: '成绩查询',
      order: 60,
      icon: Tickets,
      description: '查看所授课程已发布的小测成绩',
      status: 'pending-m1',
      plannedRouteName: 'teacher-grades',
    },
  ],
}
