import type { Component } from 'vue'
import type { RouteRecordRaw } from 'vue-router'
import type { RoleCode } from '@/types/auth'

interface ModuleMenuItemBase {
  /** 菜单项稳定标识，同一角色内唯一 */
  key: string
  label: string
  order: number
  icon: Component
  description: string
}

/**
 * 菜单项由业务模块随路由一起导出。
 * available：路由已注册，可直接导航。
 * pending-m1：仅展示规划名称，不创建路由、不渲染假页面。
 */
export type ModuleMenuItem =
  | (ModuleMenuItemBase & { status: 'available'; routeName: string })
  | (ModuleMenuItemBase & { status: 'pending-m1'; plannedRouteName: string })

export interface RoleRouteModule {
  /** 模块目录/文件标识，与 src/api 下的域文件名保持一致 */
  id: string
  /** 业务域负责人 */
  owner: string
  role: RoleCode
  routes: RouteRecordRaw[]
  menu: ModuleMenuItem[]
}
