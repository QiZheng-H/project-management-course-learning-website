import { DataBoard, Document, Finished, Reading, Setting } from '@element-plus/icons-vue'
import type { RoleRouteModule } from './types'

export const adminModule: RoleRouteModule = {
  id: 'admin',
  owner: '王浩天',
  role: 'ADMIN',
  routes: [
    {
      path: '/admin',
      name: 'admin-workbench',
      component: () => import('@/views/admin/AdminWorkbenchView.vue'),
      meta: { requiresAuth: true, roles: ['ADMIN'], title: '管理员工作台' },
    },
  ],
  menu: [
    {
      key: 'admin-workbench',
      label: '工作台',
      order: 10,
      icon: Setting,
      description: '查看当前登录身份与已开放能力',
      status: 'available',
      routeName: 'admin-workbench',
    },
    {
      key: 'admin-courses',
      label: '全部课程',
      order: 20,
      icon: Reading,
      description: '管理全部课程、章节与教学团队（全量数据范围）',
      status: 'pending-m1',
      plannedRouteName: 'admin-courses',
    },
    {
      key: 'admin-questions',
      label: '题库与组卷',
      order: 30,
      icon: DataBoard,
      description: '管理全部题库、试卷与比例规则',
      status: 'pending-m1',
      plannedRouteName: 'admin-question-bank',
    },
    {
      key: 'admin-exams',
      label: '测验与成绩',
      order: 40,
      icon: Document,
      description: '管理全部测验、答卷、批阅与成绩发布',
      status: 'pending-m1',
      plannedRouteName: 'admin-exams',
    },
    {
      key: 'admin-grades',
      label: '成绩查询',
      order: 50,
      icon: Finished,
      description: '查询全部课程已发布的小测成绩',
      status: 'pending-m1',
      plannedRouteName: 'admin-grades',
    },
  ],
}
