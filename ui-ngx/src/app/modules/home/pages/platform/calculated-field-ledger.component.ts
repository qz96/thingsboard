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

import { Component, OnDestroy, OnInit } from '@angular/core';
import { PageEvent } from '@angular/material/paginator';
import { Sort } from '@angular/material/sort';
import { MatDialog } from '@angular/material/dialog';
import { Subject } from 'rxjs';
import { debounceTime, distinctUntilChanged, takeUntil } from 'rxjs/operators';
import { PlatformDeviceService } from '@core/http/platform-device.service';
import { PageLink } from '@shared/models/page/page-link';
import { Direction, SortOrder } from '@shared/models/page/sort-order';
import {
  CalculatedFieldLedgerInfo,
  RegionOverview
} from '@shared/models/platform.models';
import {
  CalculatedFieldDetailDialogComponent,
  CalculatedFieldDetailDialogData
} from '@home/pages/platform/calculated-field-detail-dialog.component';

@Component({
  standalone: false,
  selector: 'tb-calculated-field-ledger',
  templateUrl: './calculated-field-ledger.component.html',
  styleUrls: ['./calculated-field-ledger.component.scss']
})
export class CalculatedFieldLedgerComponent implements OnInit, OnDestroy {

  regions: Array<RegionOverview> = [];
  selectedTenantId: string = null;
  type = '';
  entityType = '';
  textSearch = '';

  fields: Array<CalculatedFieldLedgerInfo> = [];
  totalElements = 0;
  pageIndex = 0;
  pageSize = 10;
  sortProperty = 'name';
  sortOrder: Direction = Direction.ASC;
  loading = false;
  loadingRegions = false;

  types = ['SIMPLE', 'SCRIPT', 'GEOFENCING', 'PROPAGATION', 'RELATED_ENTITIES_AGGREGATION',
    'ENTITY_AGGREGATION', 'ALARM'];
  entityTypes = ['DEVICE', 'ASSET', 'DEVICE_PROFILE', 'ASSET_PROFILE', 'CUSTOMER'];

  displayedColumns = ['tenantTitle', 'name', 'type', 'entityType', 'entityName',
    'outputName', 'hasExternalRefs', 'createdTime', 'actions'];

  private readonly destroy$ = new Subject<void>();
  private readonly searchSubject = new Subject<string>();

  constructor(private platformDeviceService: PlatformDeviceService,
              private dialog: MatDialog) {
  }

  ngOnInit(): void {
    this.searchSubject.pipe(
      debounceTime(300),
      distinctUntilChanged(),
      takeUntil(this.destroy$)
    ).subscribe((value: string) => {
      this.textSearch = value;
      this.pageIndex = 0;
      this.loadFields();
    });
    this.loadRegions();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  loadRegions(): void {
    this.loadingRegions = true;
    this.platformDeviceService.getRegions().subscribe({
      next: (regions) => {
        this.regions = regions;
        if (regions.length > 0) {
          this.selectedTenantId = regions[0].tenantId;
          this.loadFields();
        }
        this.loadingRegions = false;
      },
      error: () => {
        this.loadingRegions = false;
      }
    });
  }

  loadFields(): void {
    this.loading = true;
    const sortOrder: SortOrder = { property: this.sortProperty, direction: this.sortOrder };
    const pageLink = new PageLink(this.pageSize, this.pageIndex, this.textSearch || null, sortOrder);
    this.platformDeviceService.getCalculatedFieldLedger(pageLink, this.selectedTenantId,
      this.type || null, this.entityType || null).subscribe({
      next: (pageData) => {
        this.fields = pageData.data;
        this.totalElements = pageData.totalElements;
        this.loading = false;
      },
      error: () => {
        this.loading = false;
      }
    });
  }

  onRegionChange(): void {
    this.pageIndex = 0;
    this.loadFields();
  }

  onFilterChange(): void {
    this.pageIndex = 0;
    this.loadFields();
  }

  onSearch(value: string): void {
    this.searchSubject.next(value || '');
  }

  onSortChange(event: Sort): void {
    if (!event.direction) {
      this.sortProperty = 'name';
      this.sortOrder = Direction.ASC;
    } else {
      this.sortProperty = event.active;
      this.sortOrder = event.direction === 'desc' ? Direction.DESC : Direction.ASC;
    }
    this.pageIndex = 0;
    this.loadFields();
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex = event.pageIndex;
    this.pageSize = event.pageSize;
    this.loadFields();
  }

  showDetail(field: CalculatedFieldLedgerInfo): void {
    this.dialog.open<CalculatedFieldDetailDialogComponent, CalculatedFieldDetailDialogData>(
      CalculatedFieldDetailDialogComponent,
      {
        width: '760px',
        maxWidth: '95vw',
        data: {
          field
        }
      }
    );
  }

  formatTime(value: number): string {
    return value ? new Date(value).toLocaleString('zh-CN') : '—';
  }

  trackByField(index: number, field: CalculatedFieldLedgerInfo): string {
    return field.id;
  }
}
