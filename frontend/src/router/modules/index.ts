import type { RouteRecordRaw } from 'vue-router'
import { publicRoutes } from './public'
import { studentModule } from './student'
import { teacherModule } from './teacher'
import { adminModule } from './admin'
import type { RoleRouteModule } from './types'

/** 新增角色/业务域时在此登记，路由与菜单共用同一模块清单。 */
export const roleRouteModules: RoleRouteModule[] = [studentModule, teacherModule, adminModule]

export const allAppRoutes: RouteRecordRaw[] = [
  ...publicRoutes,
  ...roleRouteModules.flatMap((module) => module.routes),
]

export type { ModuleMenuItem, RoleRouteModule } from './types'
