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

import { Component, Inject, OnDestroy } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { forkJoin, Subject } from 'rxjs';
import { takeUntil } from 'rxjs/operators';
import { TranslateService } from '@ngx-translate/core';

import { AttributeService } from '@app/core/http/attribute.service';
import { DialogService } from '@core/services/dialog.service';
import { EntityId } from '@shared/models/id/entity-id';
import { AttributeData, AttributeScope } from '@shared/models/telemetry/telemetry.models';

export interface ImportAttributesDialogData {
  entityId: EntityId;
}

/**
 * 设备属性导入弹窗：JSON 格式与导出一致
 * {"SHARED_SCOPE": {"key": value, ...}, "SERVER_SCOPE": {...}}，
 * 仅针对当前设备覆盖写入对应 scope 的属性。
 */
@Component({
  standalone: false,
  selector: 'tb-import-attributes-dialog',
  templateUrl: './import-attributes-dialog.component.html',
  styleUrls: ['./import-attributes-dialog.component.scss']
})
export class ImportAttributesDialogComponent implements OnDestroy {

  jsonText = '';

  private destroy$ = new Subject<void>();

  constructor(private translate: TranslateService,
              private snackBar: MatSnackBar,
              private dialogService: DialogService,
              private dialogRef: MatDialogRef<ImportAttributesDialogComponent, boolean>,
              private attributeService: AttributeService,
              @Inject(MAT_DIALOG_DATA) public data: ImportAttributesDialogData) {
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  get parsed(): { SHARED_SCOPE: Record<string, any>; SERVER_SCOPE: Record<string, any> } | null {
    try {
      const raw = (this.jsonText || '').trim();
      if (!raw) {
        return null;
      }
      const obj = JSON.parse(raw);
      if (!obj || typeof obj !== 'object' || Array.isArray(obj)) {
        return null;
      }
      const result = {SHARED_SCOPE: {}, SERVER_SCOPE: {}};
      let hasAny = false;
      for (const scope of [AttributeScope.SHARED_SCOPE, AttributeScope.SERVER_SCOPE] as string[]) {
        const part = obj[scope];
        if (part === undefined) {
          continue;
        }
        if (!part || typeof part !== 'object' || Array.isArray(part)) {
          return null;
        }
        result[scope] = part;
        if (Object.keys(part).length > 0) {
          hasAny = true;
        }
      }
      return hasAny ? result : null;
    } catch (e) {
      return null;
    }
  }

  get isValid(): boolean {
    return this.parsed !== null;
  }

  get sharedCount(): number {
    return this.parsed ? Object.keys(this.parsed.SHARED_SCOPE).length : 0;
  }

  get serverCount(): number {
    return this.parsed ? Object.keys(this.parsed.SERVER_SCOPE).length : 0;
  }

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files && input.files.length ? input.files[0] : null;
    if (!file) {
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      this.jsonText = String(reader.result);
    };
    reader.readAsText(file);
    input.value = '';
  }

  import(): void {
    const parsed = this.parsed;
    if (!parsed) {
      return;
    }
    const text = this.translate.instant('attribute.import-attributes-confirm', {
      shared: this.sharedCount,
      server: this.serverCount
    });
    this.dialogService.confirm(
      this.translate.instant('attribute.import-attributes-title'), text
    ).subscribe(ok => {
      if (!ok) {
        return;
      }
      const requests = [];
      if (Object.keys(parsed.SHARED_SCOPE).length) {
        requests.push(this.saveScope(AttributeScope.SHARED_SCOPE, parsed.SHARED_SCOPE));
      }
      if (Object.keys(parsed.SERVER_SCOPE).length) {
        requests.push(this.saveScope(AttributeScope.SERVER_SCOPE, parsed.SERVER_SCOPE));
      }
      forkJoin(requests).pipe(takeUntil(this.destroy$)).subscribe(() => {
        this.snackBar.open(this.translate.instant('attribute.import-attributes-success'), null, {duration: 3000});
        this.dialogRef.close(true);
      });
    });
  }

  private saveScope(scope: AttributeScope, obj: Record<string, any>) {
    const attributes: Array<AttributeData> =
      Object.entries(obj).map(([key, value]) => ({key, value}));
    return this.attributeService.saveEntityAttributes(this.data.entityId, scope, attributes);
  }

}
