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
import { FormBuilder, FormGroup, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Sl651StationInfo, Sl651StationService } from '@core/http/sl651-station.service';

export interface Sl651StationDialogData {
  mode: 'create' | 'password';
  tenantId: string;
  station?: Sl651StationInfo;
}

@Component({
  standalone: false,
  selector: 'tb-sl651-station-dialog',
  templateUrl: './sl651-station-dialog.component.html'
})
export class Sl651StationDialogComponent {

  readonly isCreate: boolean;
  readonly form: FormGroup;
  submitted = false;
  saving = false;
  error: string;

  constructor(private fb: FormBuilder,
              private dialogRef: MatDialogRef<Sl651StationDialogComponent, boolean>,
              private stationService: Sl651StationService,
              @Inject(MAT_DIALOG_DATA) public data: Sl651StationDialogData) {
    this.isCreate = data.mode === 'create';
    if (this.isCreate) {
      this.form = this.fb.group({
        stationCode: ['', [Validators.required, Validators.pattern(/^[0-9A-Fa-f]{10}$/)]],
        deviceName: [''],
        accessToken: [''],
        password: [null, [Validators.min(0), Validators.max(65535)]],
        ipAllowlist: ['']
      });
    } else {
      this.form = this.fb.group({
        password: [null, [Validators.required, Validators.min(0), Validators.max(65535)]]
      });
    }
  }

  cancel(): void {
    this.dialogRef.close(false);
  }

  save(): void {
    this.submitted = true;
    if (this.form.invalid) {
      return;
    }
    this.saving = true;
    this.error = null;
    const value = this.form.getRawValue();
    const request$ = this.isCreate
      ? this.stationService.createStation({
          tenantId: this.data.tenantId,
          stationCode: value.stationCode.trim().toUpperCase(),
          deviceName: value.deviceName?.trim() || undefined,
          accessToken: value.accessToken?.trim() || undefined,
          password: value.password === null ? undefined : value.password,
          ipAllowlist: value.ipAllowlist?.trim() || undefined
        })
      : this.stationService.rotatePassword(this.data.station.stationCode, value.password);
    request$.subscribe({
      next: () => this.dialogRef.close(true),
      error: (e) => {
        this.saving = false;
        this.error = e?.error?.message || '操作失败';
      }
    });
  }
}
