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

import { NgModule } from '@angular/core';
import { CommonModule } from '@angular/common';
import { SharedModule } from '@shared/shared.module';
import { RbacRoutingModule } from '@home/pages/rbac/rbac-routing.module';
import { RoleDialogComponent } from '@home/components/rbac/role-dialog.component';
import { MenuDialogComponent } from '@home/components/rbac/menu-dialog.component';
import { UserRolesDialogComponent } from '@home/components/rbac/user-roles-dialog.component';
import { MenuTreeTableComponent } from '@home/pages/rbac/menu-tree-table.component';

@NgModule({
  declarations: [
    RoleDialogComponent,
    MenuDialogComponent,
    UserRolesDialogComponent,
    MenuTreeTableComponent
  ],
  imports: [
    CommonModule,
    SharedModule,
    RbacRoutingModule
  ]
})
export class RbacModule { }
