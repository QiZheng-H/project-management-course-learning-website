import type { RoleCode } from '@/types/auth'
import { roleRouteModules, type ModuleMenuItem } from '@/router/modules'

const modulesByRole = new Map(roleRouteModules.map((module) => [module.role, module]))

/**
 * 菜单由角色模块导出，不在布局组件里手工维护。
 * 只按模块声明顺序返回；没有路由的菜单项保持 pending-m1，不可点击。
 */
export function getRoleMenu(role: RoleCode): readonly ModuleMenuItem[] {
  const module = modulesByRole.get(role)
  if (!module) {
    return []
  }
  return [...module.menu].sort((left, right) => left.order - right.order)
}
