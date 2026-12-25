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

import { Component, EventEmitter, OnDestroy, OnInit, Output } from '@angular/core';
import { FormBuilder, FormGroup, Validators } from '@angular/forms';
import { TranslateService } from '@ngx-translate/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { StepperSelectionEvent } from '@angular/cdk/stepper';
import { Subject } from 'rxjs';
import { debounceTime, takeUntil } from 'rxjs/operators';

import { DeviceProfileService } from '@core/http/device-profile.service';
import { AttributePushService, AttributePushDeviceRow, AttributePushPreviewResult } from '@core/http/attribute-push.service';
import { PageLink } from '@shared/models/page/page-link';
import { DeviceProfileInfo } from '@shared/models/device.models';
import { DialogService } from '@core/services/dialog.service';
import { PageEvent } from '@angular/material/paginator';

@Component({
  standalone: false,
  selector: 'tb-attribute-push-create',
  templateUrl: './attribute-push-create.component.html',
  styleUrls: ['./attribute-push-create.component.scss']
})
export class AttributePushCreateComponent implements OnInit, OnDestroy {

  @Output()
  taskCreated = new EventEmitter<void>();

  /** 当前步骤（1 开始）；模板通过 [selectedIndex]="step - 1" 驱动 mat-stepper */
  step = 1;

  filterForm: FormGroup;
  attrForm: FormGroup;

  deviceProfiles: Array<DeviceProfileInfo> = [];

  preview: AttributePushPreviewResult = null;
  previewing = false;
  creating = false;

  /** 第 1 步命中设备分页表格 */
  deviceColumns: Array<string> = ['name', 'deviceProfileName', 'label', 'active'];
  deviceRows: Array<AttributePushDeviceRow> = [];
  deviceTotal = 0;
  devicePageIndex = 0;
  devicePageSize = 10;
  deviceLoading = false;

  private destroy$ = new Subject<void>();

  constructor(private fb: FormBuilder,
              private translate: TranslateService,
              private snackBar: MatSnackBar,
              private dialogService: DialogService,
              private attributePushService: AttributePushService,
              private deviceProfileService: DeviceProfileService) {
    this.filterForm = this.fb.group({
      deviceProfileId: [null],
      active: [null],
      textSearch: ['']
    });
    this.attrForm = this.fb.group({
      scope: ['SHARED_SCOPE', Validators.required],
      attributesJson: ['{\n  "config": {},\n  "configVersion": 1\n}', Validators.required],
      onlyKeys: [''],
      autoIncVersion: [false]
    });
  }

  ngOnInit(): void {
    this.deviceProfileService.getDeviceProfileInfos(new PageLink(256), null, {ignoreLoading: true})
      .pipe(takeUntil(this.destroy$))
      .subscribe(profiles => this.deviceProfiles = profiles.data);
    // 筛选条件变化即刷新命中设备（防抖，避免输入中频繁请求）
    this.filterForm.valueChanges
      .pipe(debounceTime(300), takeUntil(this.destroy$))
      .subscribe(() => this.runPreview());
    this.runPreview();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  /** 属性 JSON 实时校验：输入过程即提示，下一步按钮禁用 */
  get attributesValid(): boolean {
    try {
      const obj = JSON.parse(this.attrForm.get('attributesJson').value as string);
      return Boolean(obj && typeof obj === 'object' && !Array.isArray(obj) && Object.keys(obj).length > 0);
    } catch (e) {
      return false;
    }
  }

  get attributesError(): string {
    try {
      const obj = JSON.parse(this.attrForm.get('attributesJson').value as string);
      if (!obj || typeof obj !== 'object' || Array.isArray(obj)) {
        return this.translate.instant('attribute-push.invalid-json-type');
      }
      return this.translate.instant('attribute-push.invalid-json-empty');
    } catch (e) {
      return this.translate.instant('attribute-push.invalid-json-format');
    }
  }

  get onlyKeysList(): Array<string> {
    const raw = (this.attrForm.get('onlyKeys').value as string || '').trim();
    if (!raw) {
      return [];
    }
    return raw.split(/[,，\s]+/).map(s => s.trim()).filter(s => s.length > 0);
  }

  get onlyKeysValid(): boolean {
    const keys = this.onlyKeysList;
    if (!keys.length || !this.attributesValid) {
      return true;
    }
    const attrKeys = Object.keys(JSON.parse(this.attrForm.get('attributesJson').value as string));
    return keys.some(k => attrKeys.includes(k));
  }

  get onlyKeysError(): string {
    const attrKeys = Object.keys(JSON.parse(this.attrForm.get('attributesJson').value as string));
    return this.translate.instant('attribute-push.only-keys-mismatch', {
      keys: this.onlyKeysList.join(', '),
      attrKeys: attrKeys.join(', ')
    });
  }

  /** 步骤切换（含点击步骤头）时同步 step */
  onStepChange(event: StepperSelectionEvent): void {
    this.step = event.selectedIndex + 1;
  }

  nextFromFilter(): void {
    if (this.previewing || this.affectedCount === 0) {
      return;
    }
    this.step = 2;
  }

  validateJson(): boolean {
    const raw = this.attrForm.get('attributesJson').value as string;
    try {
      const obj = JSON.parse(raw);
      if (!obj || typeof obj !== 'object' || Array.isArray(obj) || Object.keys(obj).length === 0) {
        this.snackBar.open(this.translate.instant('attribute-push.invalid-json-object'), null, {duration: 3000});
        return false;
      }
      return true;
    } catch (e) {
      this.snackBar.open(this.translate.instant('attribute-push.invalid-json'), null, {duration: 3000});
      return false;
    }
  }

  importJson(fileInput: HTMLInputElement): void {
    const file = fileInput.files[0];
    if (!file) {
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      this.attrForm.get('attributesJson').setValue(reader.result as string);
    };
    reader.readAsText(file);
    fileInput.value = '';
  }

  exportJson(): void {
    const content = this.attrForm.get('attributesJson').value as string;
    const blob = new Blob([content], {type: 'application/json'});
    const link = document.createElement('a');
    link.href = URL.createObjectURL(blob);
    link.download = 'attribute-push-config.json';
    link.click();
    URL.revokeObjectURL(link.href);
  }

  runPreview(): void {
    this.previewing = true;
    this.devicePageIndex = 0;
    this.attributePushService.preview(this.buildFilter(), 20)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (res) => {
          this.preview = res;
          this.previewing = false;
          this.loadPreviewDevices();
        },
        error: () => {
          this.preview = null;
          this.previewing = false;
        }
      });
  }

  loadPreviewDevices(): void {
    this.deviceLoading = true;
    this.attributePushService.previewDevices(this.buildFilter(), this.devicePageIndex + 1, this.devicePageSize)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (res) => {
          this.deviceRows = res.data;
          this.deviceTotal = res.totalElements;
          this.deviceLoading = false;
        },
        error: () => {
          this.deviceRows = [];
          this.deviceTotal = 0;
          this.deviceLoading = false;
        }
      });
  }

  onDevicePageChange(event: PageEvent): void {
    this.devicePageIndex = event.pageIndex;
    this.devicePageSize = event.pageSize;
    this.loadPreviewDevices();
  }

  get affectedCount(): number {
    return this.preview ? this.preview.totalCnt : 0;
  }

  submit(): void {
    if (this.affectedCount === 0) {
      this.dialogService.alert(this.translate.instant('attribute-push.no-devices-title'),
        this.translate.instant('attribute-push.no-devices-text'));
      return;
    }
    const keys = Object.keys(JSON.parse(this.attrForm.get('attributesJson').value as string));
    const text = this.translate.instant('attribute-push.confirm-text', {
      count: this.affectedCount,
      scope: this.attrForm.get('scope').value === 'SHARED_SCOPE'
        ? this.translate.instant('attribute-push.shared-scope')
        : this.translate.instant('attribute-push.server-scope'),
      keys: keys.join(', ')
    });
    this.dialogService.confirm(this.translate.instant('attribute-push.confirm-title'), text).subscribe(ok => {
      if (!ok) {
        return;
      }
      this.creating = true;
      this.attributePushService.createTask({
        name: '',
        scope: this.attrForm.get('scope').value,
        attributes: JSON.parse(this.attrForm.get('attributesJson').value as string),
        deviceFilter: this.buildFilter(),
        onlyKeys: this.parseOnlyKeys(),
        autoIncVersion: this.attrForm.get('autoIncVersion').value
      }).subscribe({
        next: () => {
          this.creating = false;
          this.snackBar.open(this.translate.instant('attribute-push.created'), null, {duration: 3000});
          this.taskCreated.emit();
          this.step = 1;
          this.runPreview();
        },
        error: () => {
          this.creating = false;
        }
      });
    });
  }

  private buildFilter(): Record<string, unknown> {
    const value = this.filterForm.value;
    const filter: Record<string, unknown> = {};
    if (value.deviceProfileId) {
      filter.deviceProfileId = value.deviceProfileId;
    }
    if (value.active !== null && value.active !== undefined) {
      filter.active = value.active;
    }
    if (value.textSearch && value.textSearch.trim()) {
      filter.textSearch = value.textSearch.trim();
    }
    return filter;
  }

  private parseOnlyKeys(): Array<string> | undefined {
    const raw = (this.attrForm.get('onlyKeys').value as string || '').trim();
    if (!raw) {
      return undefined;
    }
    return raw.split(/[,，\s]+/).filter(s => s.length > 0);
  }

}
