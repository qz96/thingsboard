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

import { Component, Inject } from '@angular/core';
import { DialogComponent } from '@shared/components/dialog.component';
import { Store } from '@ngrx/store';
import { AppState } from '@core/core.state';
import { Router } from '@angular/router';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { FormBuilder, FormGroup, Validators } from '@angular/forms';
import { TranslateService } from '@ngx-translate/core';
import { mergeMap, map } from 'rxjs/operators';
import { forkJoin, of } from 'rxjs';
import { deepTrim } from '@core/utils';
import { Authority } from '@shared/models/authority.enum';
import {
  buildRbacMenuTree,
  RBAC_MENU_TYPE_FOLDER,
  RBAC_ROLE_TYPE_PRESET,
  RbacMenuTreeNode,
  RbacRole,
  rbacAuthorityNames,
  rbacBaseAuthorities,
  rbacOperationList,
  rbacOperationNames,
  RbacRolePermission,
  rbacResourceList,
  rbacResourceNames
} from '@shared/models/rbac.models';
import { RbacService } from '@core/http/rbac.service';

export interface RoleDialogData {
  isAdd?: boolean;
  role?: RbacRole;
}

@Component({
  standalone: false,
  selector: 'tb-role-dialog',
  templateUrl: './role-dialog.component.html',
  styleUrls: ['./role-dialog.component.scss']
})
export class RoleDialogComponent extends DialogComponent<RoleDialogComponent, RbacRole> {

  readonly baseAuthorities = rbacBaseAuthorities;
  readonly authorityNames = rbacAuthorityNames;
  readonly resources = rbacResourceList;
  readonly operations = rbacOperationList;
  readonly resourceNames = rbacResourceNames;
  readonly operationNames = rbacOperationNames;
  readonly folderType = RBAC_MENU_TYPE_FOLDER;

  isAdd = false;
  readOnly = false;   // 系统预置角色只读
  title: string;

  roleFormGroup: FormGroup;

  menuNodes: Array<RbacMenuTreeNode> = [];
  checkedMenuIds = new Set<string>();
  permissionSet = new Set<string>();  // 格式：'RESOURCE:OPERATION'

  constructor(protected store: Store<AppState>,
              protected router: Router,
              protected dialogRef: MatDialogRef<RoleDialogComponent, RbacRole>,
              @Inject(MAT_DIALOG_DATA) public data: RoleDialogData,
              private fb: FormBuilder,
              private rbacService: RbacService,
              private translate: TranslateService) {
    super(store, router, dialogRef);

    const role = this.data.role;
    this.isAdd = !!this.data.isAdd;
    this.readOnly = !this.isAdd && role && role.roleType === RBAC_ROLE_TYPE_PRESET;
    this.title = this.isAdd ? 'rbac.add-role' : (this.readOnly ? 'rbac.view-role' : 'rbac.edit-role');

    this.roleFormGroup = this.fb.group({
      name: [role ? role.name : '', [Validators.required, Validators.maxLength(255), Validators.pattern(/.*\S.*/)]],
      description: [role ? role.description : '', [Validators.maxLength(1024)]],
      baseAuthority: [role ? role.baseAuthority : Authority.TENANT_ADMIN, [Validators.required]],
      status: [role ? role.status : 1]
    });
    if (this.readOnly) {
      this.roleFormGroup.disable();
    }

    this.loadRoleConfig(role);
  }

  private loadRoleConfig(role: RbacRole) {
    this.rbacService.getAllMenus().pipe(
      map(catalog => buildRbacMenuTree(catalog.filter(menu => menu.status !== -1),
        key => this.translate.instant(key) || key)),
      mergeMap(nodes => {
        this.menuNodes = nodes;
        if (role && role.id && role.id.id) {
          return forkJoin([
            this.rbacService.getRolePermissions(role.id.id),
            this.rbacService.getRoleMenus(role.id.id)
          ]).pipe(map(([permissions, menuIds]) => ({permissions, menuIds})));
        }
        return of({permissions: [] as Array<RbacRolePermission>, menuIds: [] as Array<string>});
      })
    ).subscribe(({permissions, menuIds}) => {
      this.checkedMenuIds = new Set(menuIds || []);
      this.permissionSet = new Set((permissions || []).map(p => `${p.resource}:${p.operation}`));
    });
  }

  // ============ 菜单树勾选 ============

  private collectNodeIds(node: RbacMenuTreeNode, acc: Array<string> = []): Array<string> {
    acc.push(node.menu.id);
    node.children.forEach(child => this.collectNodeIds(child, acc));
    return acc;
  }

  isNodeChecked(node: RbacMenuTreeNode): boolean {
    return this.collectNodeIds(node).every(id => this.checkedMenuIds.has(id));
  }

  isNodeIndeterminate(node: RbacMenuTreeNode): boolean {
    const ids = this.collectNodeIds(node);
    const checkedCount = ids.filter(id => this.checkedMenuIds.has(id)).length;
    return checkedCount > 0 && checkedCount < ids.length;
  }

  toggleMenuNode(node: RbacMenuTreeNode, checked: boolean) {
    this.collectNodeIds(node).forEach(id => {
      if (checked) {
        this.checkedMenuIds.add(id);
      } else {
        this.checkedMenuIds.delete(id);
      }
    });
  }

  // ============ 权限矩阵勾选 ============

  hasPermission(resource: string, operation: string): boolean {
    return this.permissionSet.has(`${resource}:${operation}`);
  }

  setPermission(resource: string, operation: string, checked: boolean) {
    const key = `${resource}:${operation}`;
    if (checked) {
      this.permissionSet.add(key);
    } else {
      this.permissionSet.delete(key);
    }
  }

  clearAllPermissions() {
    this.permissionSet.clear();
  }

  cancel(): void {
    this.dialogRef.close(null);
  }

  save(): void {
    if (this.roleFormGroup.invalid) {
      this.roleFormGroup.markAllAsTouched();
      return;
    }
    const role: RbacRole = {...this.data.role, ...this.roleFormGroup.getRawValue()};
    role.roleType = this.data.role ? this.data.role.roleType : 0;
    this.rbacService.saveRole(deepTrim(role)).pipe(
      mergeMap(saved => {
        if (this.readOnly || !saved.id) {
          return of(saved);
        }
        const permissions: Array<RbacRolePermission> = Array.from(this.permissionSet).map(key => {
          const [resource, operation] = key.split(':');
          return {resource, operation} as RbacRolePermission;
        });
        return forkJoin([
          this.rbacService.saveRolePermissions(saved.id.id, permissions),
          this.rbacService.saveRoleMenus(saved.id.id, Array.from(this.checkedMenuIds))
        ]).pipe(map(() => saved));
      })
    ).subscribe(saved => this.dialogRef.close(saved));
  }

}
