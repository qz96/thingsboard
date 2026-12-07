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
import { TranslateService } from '@ngx-translate/core';
import { forkJoin, of } from 'rxjs';
import { map } from 'rxjs/operators';
import { PageLink } from '@shared/models/page/page-link';
import {
  RBAC_STATUS_ENABLED,
  RbacRole,
  rbacAuthorityNames
} from '@shared/models/rbac.models';
import { RbacService } from '@core/http/rbac.service';
import { User } from '@shared/models/user.model';

export interface UserRolesDialogData {
  user: User;
}

@Component({
  standalone: false,
  selector: 'tb-user-roles-dialog',
  templateUrl: './user-roles-dialog.component.html',
  styleUrls: ['./user-roles-dialog.component.scss']
})
export class UserRolesDialogComponent extends DialogComponent<UserRolesDialogComponent, void> {

  roles: Array<RbacRole> = [];
  selectedRoleIds = new Set<string>();
  loading = true;

  constructor(protected store: Store<AppState>,
              protected router: Router,
              protected dialogRef: MatDialogRef<UserRolesDialogComponent, void>,
              @Inject(MAT_DIALOG_DATA) public data: UserRolesDialogData,
              private rbacService: RbacService,
              private translate: TranslateService) {
    super(store, router, dialogRef);
    this.loadData();
  }

  private loadData() {
    const user = this.data.user;
    forkJoin([
      this.rbacService.getUserRoles(user.id.id),
      this.rbacService.getRoles(new PageLink(200, 0))
    ]).subscribe(([userRoles, rolesPage]) => {
      this.roles = (rolesPage.data || []).filter(role =>
        role.baseAuthority === user.authority && role.status === RBAC_STATUS_ENABLED);
      this.selectedRoleIds = new Set((userRoles || []).map(role => role.id ? role.id.id : null).filter(id => !!id));
      this.loading = false;
    });
  }

  isRoleSelected(role: RbacRole): boolean {
    return this.selectedRoleIds.has(role.id ? role.id.id : null);
  }

  toggleRole(role: RbacRole, checked: boolean) {
    const roleId = role.id ? role.id.id : null;
    if (checked) {
      this.selectedRoleIds.add(roleId);
    } else {
      this.selectedRoleIds.delete(roleId);
    }
  }

  get authorityLabel(): string {
    return this.translate.instant(rbacAuthorityNames.get(this.data.user.authority) || this.data.user.authority);
  }

  cancel(): void {
    this.dialogRef.close(null);
  }

  save(): void {
    this.rbacService.setUserRoles(this.data.user.id.id, Array.from(this.selectedRoleIds))
      .subscribe(() => this.dialogRef.close(null));
  }

}
