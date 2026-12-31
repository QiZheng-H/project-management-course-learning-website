import { Collection, Notebook, Reading, Tickets } from '@element-plus/icons-vue'
import type { RoleRouteModule } from './types'

export const studentModule: RoleRouteModule = {
  id: 'student',
  owner: '朱文清',
  role: 'STUDENT',
  routes: [
    {
      path: '/student',
      name: 'student-workbench',
      component: () => import('@/views/student/StudentWorkbenchView.vue'),
      meta: { requiresAuth: true, roles: ['STUDENT'], title: '学员工作台' },
    },
    {
      path: '/student/exams',
      name: 'student-exam',
      component: () => import('@/views/student/StudentExamView.vue'),
      meta: { requiresAuth: true, roles: ['STUDENT'], title: '在线小测验' },
    },
    {
      path: '/student/grades',
      name: 'student-grades',
      component: () => import('@/views/student/StudentGradesView.vue'),
      meta: { requiresAuth: true, roles: ['STUDENT'], title: '我的小测成绩' },
    },
  ],
  menu: [
    {
      key: 'student-workbench',
      label: '工作台',
      order: 10,
      icon: Reading,
      description: '查看当前登录身份与已开放能力',
      status: 'available',
      routeName: 'student-workbench',
    },
    {
      key: 'student-courses',
      label: '课程与选课',
      order: 20,
      icon: Collection,
      description: '浏览已发布课程、查看章节并选课',
      status: 'pending-m1',
      plannedRouteName: 'student-courses',
    },
    {
      key: 'student-learning',
      label: '在线小测验',
      order: 30,
      icon: Notebook,
      description: '学习课程内容并参加在线小测验',
      status: 'available',
      routeName: 'student-exam',
    },
    {
      key: 'student-grades',
      label: '我的小测成绩',
      order: 40,
      icon: Tickets,
      description: '查看教师确认发布后的小测成绩',
      status: 'available',
      routeName: 'student-grades',
    },
  ],
}
