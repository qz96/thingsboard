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

import { RouterModule, Routes } from '@angular/router';
import { NgModule } from '@angular/core';
import { EntitiesTableComponent } from '@home/components/entity/entities-table.component';
import { Authority } from '@shared/models/authority.enum';
import { MenuId } from '@core/services/menu.models';
import { RolesTableConfigResolver } from '@home/pages/rbac/roles-table-config.resolver';
import { MenuTreeTableComponent } from '@home/pages/rbac/menu-tree-table.component';

const routes: Routes = [
  {
    path: 'roles',
    component: EntitiesTableComponent,
    data: {
      auth: [Authority.SYS_ADMIN, Authority.TENANT_ADMIN],
      title: 'rbac.role-management',
      breadcrumb: {
        menuId: MenuId.role_management
      }
    },
    resolve: {
      entitiesTableConfig: RolesTableConfigResolver
    }
  },
  {
    path: 'menus',
    component: MenuTreeTableComponent,
    data: {
      auth: [Authority.SYS_ADMIN],
      title: 'rbac.menu-management',
      breadcrumb: {
        menuId: MenuId.menu_management
      }
    }
  }
];

@NgModule({
  providers: [
    RolesTableConfigResolver
  ],
  imports: [RouterModule.forChild(routes)],
  exports: [RouterModule]
})
export class RbacRoutingModule { }
