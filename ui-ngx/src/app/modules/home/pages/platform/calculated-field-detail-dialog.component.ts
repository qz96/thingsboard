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
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { AuthService } from '@core/auth/auth.service';
import { CalculatedFieldLedgerInfo } from '@shared/models/platform.models';
import { User } from '@shared/models/user.model';
import {
  RegionAccountSelectDialogComponent,
  RegionAccountSelectDialogData
} from '@home/pages/platform/region-account-select-dialog.component';

export interface CalculatedFieldDetailDialogData {
  field: CalculatedFieldLedgerInfo;
}

@Component({
  standalone: false,
  selector: 'tb-calculated-field-detail-dialog',
  templateUrl: './calculated-field-detail-dialog.component.html',
  styleUrls: ['./calculated-field-detail-dialog.component.scss']
})
export class CalculatedFieldDetailDialogComponent {

  constructor(@Inject(MAT_DIALOG_DATA) public data: CalculatedFieldDetailDialogData,
              private dialogRef: MatDialogRef<CalculatedFieldDetailDialogComponent>,
              private dialog: MatDialog,
              private authService: AuthService) {
  }

  get configurationText(): string {
    const configuration = this.data.field.configuration;
    return configuration ? JSON.stringify(configuration, null, 2) : '—';
  }

  formatTime(value: number): string {
    return value ? new Date(value).toLocaleString('zh-CN') : '—';
  }

  enterRegion(): void {
    const field = this.data.field;
    this.dialog.open<RegionAccountSelectDialogComponent, RegionAccountSelectDialogData, User>(
      RegionAccountSelectDialogComponent,
      {
        width: '480px',
        panelClass: ['tb-dialog', 'tb-fullscreen-dialog'],
        data: {
          tenantId: field.tenantId,
          regionTitle: field.tenantTitle
        }
      }
    ).afterClosed().subscribe((admin: User) => {
      if (admin) {
        this.dialogRef.close();
        this.authService.loginAsUser(admin.id.id).subscribe();
      }
    });
  }

  close(): void {
    this.dialogRef.close();
  }

}
