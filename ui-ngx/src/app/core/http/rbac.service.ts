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

import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { defaultHttpOptionsFromConfig, RequestConfig } from '@core/http/http-utils';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { PageLink } from '@shared/models/page/page-link';
import { PageData } from '@shared/models/page/page-data';
import { RbacMenu, RbacMenuRow, RbacRole, RbacRolePermission } from '@shared/models/rbac.models';

@Injectable({
  providedIn: 'root'
})
export class RbacService {

  constructor(
    private http: HttpClient
  ) {}

  // ============ 当前用户菜单下发 ============

  public getUserMenuInfo(config?: RequestConfig): Observable<Array<RbacMenu>> {
    return this.http.get<Array<RbacMenu>>('/api/auth/user/menuInfo', defaultHttpOptionsFromConfig(config));
  }

  // ============ 菜单目录管理 ============

  public getAllMenus(config?: RequestConfig): Observable<Array<RbacMenu>> {
    return this.http.get<Array<RbacMenu>>('/api/menu', defaultHttpOptionsFromConfig(config));
  }

  public updateMenuStatus(menuId: string, status: number, config?: RequestConfig): Observable<RbacMenu> {
    return this.http.put<RbacMenu>(`/api/menu/${menuId}/status`, {status}, defaultHttpOptionsFromConfig(config));
  }

  public saveMenu(menu: RbacMenu, config?: RequestConfig): Observable<RbacMenu> {
    return this.http.post<RbacMenu>('/api/menu', menu, defaultHttpOptionsFromConfig(config));
  }

  public deleteMenu(menuId: string, config?: RequestConfig) {
    return this.http.delete(`/api/menu/${menuId}`, defaultHttpOptionsFromConfig(config));
  }

  // ============ 角色管理 ============

  public getRoleById(roleId: string, config?: RequestConfig): Observable<RbacRole> {
    return this.http.get<RbacRole>(`/api/role/${roleId}`, defaultHttpOptionsFromConfig(config));
  }

  public getRoles(pageLink: PageLink, config?: RequestConfig): Observable<PageData<RbacRole>> {
    return this.http.get<PageData<RbacRole>>(`/api/roles${pageLink.toQuery()}`, defaultHttpOptionsFromConfig(config));
  }

  public saveRole(role: RbacRole, config?: RequestConfig): Observable<RbacRole> {
    return this.http.post<RbacRole>('/api/role', role, defaultHttpOptionsFromConfig(config));
  }

  public deleteRole(roleId: string, config?: RequestConfig) {
    return this.http.delete(`/api/role/${roleId}`, defaultHttpOptionsFromConfig(config));
  }

  public getRolePermissions(roleId: string, config?: RequestConfig): Observable<Array<RbacRolePermission>> {
    return this.http.get<Array<RbacRolePermission>>(`/api/role/${roleId}/permissions`, defaultHttpOptionsFromConfig(config));
  }

  public saveRolePermissions(roleId: string, permissions: Array<RbacRolePermission>, config?: RequestConfig): Observable<void> {
    return this.http.put<void>(`/api/role/${roleId}/permissions`, permissions, defaultHttpOptionsFromConfig(config));
  }

  public getRoleMenus(roleId: string, config?: RequestConfig): Observable<Array<string>> {
    return this.http.get<Array<string>>(`/api/role/${roleId}/menus`, defaultHttpOptionsFromConfig(config));
  }

  public saveRoleMenus(roleId: string, menuIds: Array<string>, config?: RequestConfig): Observable<void> {
    return this.http.put<void>(`/api/role/${roleId}/menus`, menuIds, defaultHttpOptionsFromConfig(config));
  }

  // ============ 用户-角色绑定 ============

  public getUserRoles(userId: string, config?: RequestConfig): Observable<Array<RbacRole>> {
    return this.http.get<Array<RbacRole>>(`/api/user/${userId}/roles`, defaultHttpOptionsFromConfig(config));
  }

  public setUserRoles(userId: string, roleIds: Array<string>, config?: RequestConfig): Observable<void> {
    return this.http.put<void>(`/api/user/${userId}/roles`, roleIds, defaultHttpOptionsFromConfig(config));
  }

  public getMenuListAsPageData(config?: RequestConfig): Observable<PageData<RbacMenuRow>> {
    return this.getAllMenus(config).pipe(
      map(menus => ({
        data: menus.sort((a, b) => a.sortOrder - b.sortOrder),
        totalPages: 1,
        totalElements: menus.length,
        hasNext: false
      }) as unknown as PageData<RbacMenuRow>)
    );
  }

}
