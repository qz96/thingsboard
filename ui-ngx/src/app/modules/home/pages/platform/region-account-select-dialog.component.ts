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

import { Component, Inject, OnInit } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { UserService } from '@core/http/user.service';
import { PageLink } from '@shared/models/page/page-link';
import { User } from '@shared/models/user.model';

export interface RegionAccountSelectDialogData {
  tenantId: string;
  regionTitle?: string;
}

@Component({
  standalone: false,
  selector: 'tb-region-account-select-dialog',
  templateUrl: './region-account-select-dialog.component.html',
  styleUrls: ['./region-account-select-dialog.component.scss']
})
export class RegionAccountSelectDialogComponent implements OnInit {

  admins: Array<User> = [];
  selectedUserId: string = null;
  loading = true;

  constructor(@Inject(MAT_DIALOG_DATA) public data: RegionAccountSelectDialogData,
              public dialogRef: MatDialogRef<RegionAccountSelectDialogComponent, User>,
              private userService: UserService) {
  }

  ngOnInit(): void {
    this.userService.getTenantAdmins(this.data.tenantId, new PageLink(100, 0)).subscribe({
      next: (pageData) => {
        this.admins = pageData.data || [];
        if (this.admins.length === 1) {
          this.selectedUserId = this.admins[0].id.id;
        }
        this.loading = false;
      },
      error: () => {
        this.loading = false;
      }
    });
  }

  userLabel(user: User): string {
    const name = [user.firstName, user.lastName].filter(part => !!part).join(' ');
    return name || user.email;
  }

  trackByUserId(_index: number, user: User): string {
    return user.id.id;
  }

  confirm(): void {
    const selected = this.admins.find(user => user.id.id === this.selectedUserId);
    this.dialogRef.close(selected || null);
  }

}
