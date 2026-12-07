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
  RegionOverview,
  RuleChainLedgerInfo
} from '@shared/models/platform.models';
import {
  RuleChainDistributionDialogComponent,
  RuleChainDistributionDialogData
} from '@home/pages/platform/rule-chain-distribution-dialog.component';

@Component({
  standalone: false,
  selector: 'tb-rule-chain-ledger',
  templateUrl: './rule-chain-ledger.component.html',
  styleUrls: ['./rule-chain-ledger.component.scss']
})
export class RuleChainLedgerComponent implements OnInit, OnDestroy {

  regions: Array<RegionOverview> = [];
  selectedTenantId: string = null;
  ruleChainType = 'CORE';
  root: boolean = null;
  textSearch = '';

  chains: Array<RuleChainLedgerInfo> = [];
  totalElements = 0;
  pageIndex = 0;
  pageSize = 10;
  sortProperty = 'name';
  sortOrder: Direction = Direction.ASC;
  loading = false;
  loadingRegions = false;

  displayedColumns = ['tenantTitle', 'name', 'type', 'root', 'nodeCount', 'description', 'createdTime', 'actions'];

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
      this.loadChains();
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
          this.loadChains();
        }
        this.loadingRegions = false;
      },
      error: () => {
        this.loadingRegions = false;
      }
    });
  }

  loadChains(): void {
    this.loading = true;
    const sortOrder: SortOrder = { property: this.sortProperty, direction: this.sortOrder };
    const pageLink = new PageLink(this.pageSize, this.pageIndex, this.textSearch || null, sortOrder);
    this.platformDeviceService.getRuleChainLedger(pageLink, this.selectedTenantId,
      this.ruleChainType, this.root).subscribe({
      next: (pageData) => {
        this.chains = pageData.data;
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
    this.loadChains();
  }

  onFilterChange(): void {
    this.pageIndex = 0;
    this.loadChains();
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
    this.loadChains();
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex = event.pageIndex;
    this.pageSize = event.pageSize;
    this.loadChains();
  }

  distribute(chain: RuleChainLedgerInfo): void {
    this.dialog.open<RuleChainDistributionDialogComponent, RuleChainDistributionDialogData>(
      RuleChainDistributionDialogComponent,
      {
        width: '860px',
        maxWidth: '95vw',
        data: {
          ruleChain: chain,
          regions: this.regions
        }
      }
    ).afterClosed().subscribe((changed: boolean) => {
      if (changed) {
        this.loadChains();
      }
    });
  }

  formatTime(value: number): string {
    return value ? new Date(value).toLocaleString('zh-CN') : '—';
  }

  trackByChain(index: number, chain: RuleChainLedgerInfo): string {
    return chain.id;
  }
}
