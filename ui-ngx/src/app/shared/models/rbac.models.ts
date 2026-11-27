///
/// Copyright © 2016-2025 The Thingsboard Authors
///
/// Licensed under the Apache License, Version 2.0 (the "License");
/// you may not use this file except in compliance with the License.
/// You may obtain a copy of the License at
///
///     http://www.apache.org/licenses/LICENSE-2.0
///
/// Unless required by applicable law or agreed to in writing, software
/// distributed under the License is distributed on an "AS IS" BASIS,
/// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
/// See the License for the specific language governing permissions and
/// limitations under the License.
///

import { Authority } from '@shared/models/authority.enum';
import { BaseData } from '@shared/models/base-data';
import { HasUUID } from '@shared/models/id/has-uuid';

/**
 * RBAC 配置化改造前端模型（与后端 common/data/.../rbac DTO 对应）。
 * EntityId 在 REST 中序列化为 {entityType, id} 对象。
 */

export interface RbacEntityId {
  entityType?: string;
  id: string;
}

export interface RbacRole {
  id?: RbacEntityId;
  createdTime?: number;
  updatedTime?: number;
  tenantId?: RbacEntityId;
  name: string;
  description?: string;
  roleType: number;            // 0=自定义 1=系统预置(只读)
  baseAuthority: Authority;
  status: number;              // 1=启用 0=停用 -1=已删除
}

export interface RbacMenu {
  id: string;                  // UUID 字符串
  createdTime?: number;
  menuId: string;              // 前端菜单 key（与 MenuId 枚举对齐）
  parentId?: string;
  name: string;                // i18n key 或显示名
  path?: string;
  icon?: string;
  menuType: number;            // 1=目录(toggle) 2=菜单(link)
  sortOrder: number;
  status: number;              // 1=启用 0=停用 -1=已删除
}

// 表格组件泛型要求 BaseData<HasId>；MenuInfo.id 运行时为纯 UUID 字符串，用 Row 类型桥接
export type RbacMenuRow = Omit<RbacMenu, 'id'> & BaseData<HasUUID>;

export interface RbacRolePermission {
  roleId?: string;
  resource: string;            // 后端 Resource 枚举名
  operation: string;           // 后端 Operation 枚举名
}

export const RBAC_ROLE_TYPE_PRESET = 1;
export const RBAC_STATUS_ENABLED = 1;
export const RBAC_STATUS_DISABLED = 0;
export const RBAC_MENU_TYPE_FOLDER = 1;
export const RBAC_MENU_TYPE_PAGE = 2;

export const rbacResourceList: string[] = [
  'ADMIN_SETTINGS', 'ALARM', 'DEVICE', 'ASSET', 'CUSTOMER', 'DASHBOARD', 'ENTITY_VIEW',
  'TENANT', 'RULE_CHAIN', 'USER', 'WIDGETS_BUNDLE', 'WIDGET_TYPE', 'OAUTH2_CLIENT', 'DOMAIN',
  'MOBILE_APP', 'MOBILE_APP_BUNDLE', 'OAUTH2_CONFIGURATION_TEMPLATE', 'TENANT_PROFILE',
  'DEVICE_PROFILE', 'ASSET_PROFILE', 'API_USAGE_STATE', 'TB_RESOURCE', 'OTA_PACKAGE', 'EDGE',
  'RPC', 'QUEUE', 'VERSION_CONTROL', 'NOTIFICATION', 'MOBILE_APP_SETTINGS', 'JOB', 'AI_MODEL',
  'ANDROID_APP'
];

export const rbacOperationList: string[] = [
  'ALL', 'CREATE', 'READ', 'WRITE', 'DELETE', 'ASSIGN_TO_CUSTOMER', 'UNASSIGN_FROM_CUSTOMER',
  'RPC_CALL', 'READ_CREDENTIALS', 'WRITE_CREDENTIALS', 'READ_ATTRIBUTES', 'WRITE_ATTRIBUTES',
  'READ_TELEMETRY', 'WRITE_TELEMETRY', 'CLAIM_DEVICES', 'ASSIGN_TO_TENANT',
  'READ_CALCULATED_FIELD', 'WRITE_CALCULATED_FIELD'
];

export const rbacResourceNames = new Map<string, string>([
  ['ADMIN_SETTINGS', '系统设置'],
  ['ALARM', '告警'],
  ['DEVICE', '设备'],
  ['ASSET', '资产'],
  ['CUSTOMER', '客户'],
  ['DASHBOARD', '仪表盘'],
  ['ENTITY_VIEW', '实体视图'],
  ['TENANT', '租户'],
  ['RULE_CHAIN', '规则链'],
  ['USER', '用户'],
  ['WIDGETS_BUNDLE', '组件包'],
  ['WIDGET_TYPE', '组件'],
  ['OAUTH2_CLIENT', 'OAuth2 客户端'],
  ['DOMAIN', '域名'],
  ['MOBILE_APP', '移动应用'],
  ['MOBILE_APP_BUNDLE', '移动应用包'],
  ['OAUTH2_CONFIGURATION_TEMPLATE', 'OAuth2 配置模板'],
  ['TENANT_PROFILE', '租户配置'],
  ['DEVICE_PROFILE', '设备配置'],
  ['ASSET_PROFILE', '资产配置'],
  ['API_USAGE_STATE', 'API 用量'],
  ['TB_RESOURCE', '资源库'],
  ['OTA_PACKAGE', 'OTA 升级包'],
  ['EDGE', '边缘实例'],
  ['RPC', 'RPC 命令'],
  ['QUEUE', '消息队列'],
  ['VERSION_CONTROL', '版本控制'],
  ['NOTIFICATION', '通知'],
  ['MOBILE_APP_SETTINGS', '移动应用设置'],
  ['JOB', '任务'],
  ['AI_MODEL', 'AI 模型'],
  ['ANDROID_APP', '安卓应用']
]);

export const rbacOperationNames = new Map<string, string>([
  ['ALL', '全部操作'],
  ['CREATE', '创建'],
  ['READ', '读取'],
  ['WRITE', '写入'],
  ['DELETE', '删除'],
  ['ASSIGN_TO_CUSTOMER', '分配给客户'],
  ['UNASSIGN_FROM_CUSTOMER', '从客户取消分配'],
  ['RPC_CALL', 'RPC 调用'],
  ['READ_CREDENTIALS', '读取凭据'],
  ['WRITE_CREDENTIALS', '写入凭据'],
  ['READ_ATTRIBUTES', '读取属性'],
  ['WRITE_ATTRIBUTES', '写入属性'],
  ['READ_TELEMETRY', '读取遥测'],
  ['WRITE_TELEMETRY', '写入遥测'],
  ['CLAIM_DEVICES', '认领设备'],
  ['ASSIGN_TO_TENANT', '分配给租户'],
  ['READ_CALCULATED_FIELD', '读取计算字段'],
  ['WRITE_CALCULATED_FIELD', '写入计算字段']
]);

export const rbacBaseAuthorities: Authority[] = [
  Authority.TENANT_ADMIN,
  Authority.CUSTOMER_USER,
  Authority.TENANT_VIEWER,
  Authority.SYS_ADMIN
];

export const rbacAuthorityNames = new Map<Authority, string>([
  [Authority.TENANT_ADMIN, '租户管理员'],
  [Authority.CUSTOMER_USER, '客户用户'],
  [Authority.TENANT_VIEWER, '租户只读用户'],
  [Authority.SYS_ADMIN, '系统管理员']
]);

export interface RbacMenuTreeNode {
  menu: RbacMenu;
  label: string;
  children: RbacMenuTreeNode[];
}

export function buildRbacMenuTree(menus: Array<RbacMenu>, translateFn: (key: string) => string): Array<RbacMenuTreeNode> {
  const byId = new Map<string, RbacMenuTreeNode>();
  menus.forEach(menu => {
    byId.set(menu.id, {menu, label: translateFn(menu.name), children: []});
  });
  const roots: Array<RbacMenuTreeNode> = [];
  menus.forEach(menu => {
    const node = byId.get(menu.id);
    if (menu.parentId && byId.has(menu.parentId)) {
      byId.get(menu.parentId).children.push(node);
    } else {
      roots.push(node);
    }
  });
  const sortNodes = (nodes: Array<RbacMenuTreeNode>) => {
    nodes.sort((a, b) => a.menu.sortOrder - b.menu.sortOrder);
    nodes.forEach(node => sortNodes(node.children));
  };
  sortNodes(roots);
  return roots;
}
