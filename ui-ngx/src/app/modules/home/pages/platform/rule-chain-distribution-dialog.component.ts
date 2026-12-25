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
import { MatSnackBar } from '@angular/material/snack-bar';
import { AdminService } from '@core/http/admin.service';
import { PlatformDeviceService } from '@core/http/platform-device.service';
import {
  RegionOverview,
  RuleChainCheckResult,
  RuleChainLedgerInfo
} from '@shared/models/platform.models';
import {
  ExistingTargetStrategy,
  MissingTargetStrategy,
  SyncRuleChainRequest,
  SyncRuleChainResult
} from '@shared/models/rule-chain.models';

export interface RuleChainDistributionDialogData {
  ruleChain: RuleChainLedgerInfo;
  regions: Array<RegionOverview>;
}

@Component({
  standalone: false,
  selector: 'tb-rule-chain-distribution-dialog',
  templateUrl: './rule-chain-distribution-dialog.component.html',
  styleUrls: ['./rule-chain-distribution-dialog.component.scss']
})
export class RuleChainDistributionDialogComponent implements OnInit {

  targetTenantIds: Array<string> = [];
  existingTargetStrategy = ExistingTargetStrategy.SKIP;
  missingTargetStrategy = MissingTargetStrategy.CREATE;
  checkResult: RuleChainCheckResult = null;
  result: SyncRuleChainResult = null;
  checking = false;
  loading = false;
  regionSearch = '';

  strategies = [
    { value: ExistingTargetStrategy.SKIP, label: '跳过 (SKIP)' },
    { value: ExistingTargetStrategy.OVERWRITE, label: '覆盖 (OVERWRITE)' }
  ];

  missingStrategies = [
    { value: MissingTargetStrategy.CREATE, label: '新增 (CREATE)' },
    { value: MissingTargetStrategy.SKIP, label: '跳过 (SKIP)' }
  ];

  constructor(@Inject(MAT_DIALOG_DATA) public data: RuleChainDistributionDialogData,
              private dialogRef: MatDialogRef<RuleChainDistributionDialogComponent>,
              private platformDeviceService: PlatformDeviceService,
              private adminService: AdminService,
              private snackBar: MatSnackBar) {
  }

  ngOnInit(): void {
    this.checking = true;
    this.platformDeviceService.checkRuleChain(this.data.ruleChain.tenantId, this.data.ruleChain.id).subscribe({
      next: (result) => {
        this.checkResult = result;
        this.checking = false;
      },
      error: () => {
        this.checking = false;
      }
    });
  }

  get targetRegions(): Array<RegionOverview> {
    return this.data.regions.filter(region => region.tenantId !== this.data.ruleChain.tenantId);
  }

  /** 按搜索词过滤后的可选区域列表 */
  get filteredRegions(): Array<RegionOverview> {
    const search = this.regionSearch ? this.regionSearch.trim().toLowerCase() : '';
    return this.targetRegions.filter(region =>
      !search || (region.title || region.tenantId || '').toLowerCase().includes(search));
  }

  /** 已选区域名称摘要（提交前核对用） */
  get selectedRegionsSummary(): Array<string> {
    return this.targetRegions
      .filter(region => this.targetTenantIds.includes(region.tenantId))
      .map(region => region.title || region.tenantId);
  }

  onRegionSearchChange(): void {
    // 搜索仅影响列表过滤，不改变已选集合
  }

  selectAllFiltered(): void {
    for (const region of this.filteredRegions) {
      if (!this.targetTenantIds.includes(region.tenantId)) {
        this.targetTenantIds = this.targetTenantIds.concat(region.tenantId);
      }
    }
  }

  clearSelection(): void {
    this.targetTenantIds = [];
  }

  isTargetSelected(tenantId: string): boolean {
    return this.targetTenantIds.includes(tenantId);
  }

  toggleTarget(tenantId: string, checked: boolean): void {
    if (checked) {
      if (!this.targetTenantIds.includes(tenantId)) {
        this.targetTenantIds = this.targetTenantIds.concat(tenantId);
      }
    } else {
      this.targetTenantIds = this.targetTenantIds.filter(id => id !== tenantId);
    }
  }

  get canExecute(): boolean {
    return !!this.checkResult?.selfContained && this.targetTenantIds.length > 0 && !this.loading;
  }

  run(dryRun: boolean): void {
    if (!this.canExecute) {
      return;
    }
    this.loading = true;
    const request: SyncRuleChainRequest = {
      sourceTenantId: this.data.ruleChain.tenantId,
      sourceRuleChainId: this.data.ruleChain.id,
      ruleChainType: this.data.ruleChain.type,
      existingTargetStrategy: this.existingTargetStrategy,
      missingTargetStrategy: this.missingTargetStrategy,
      targetTenantIds: this.targetTenantIds,
      dryRun
    };
    this.adminService.syncRuleChain(request).subscribe({
      next: (result) => {
        this.result = result;
        this.loading = false;
        this.snackBar.open(dryRun ? '试运行完成' : '分发完成', null, {duration: 3000});
      },
      error: () => {
        this.loading = false;
      }
    });
  }

  close(): void {
    this.dialogRef.close(!!this.result && !this.result.failed);
  }

  statusLabel(status: string): string {
    switch (status) {
      case 'CREATED':
        return '新建';
      case 'UPDATED':
        return '更新';
      case 'SKIPPED':
        return '跳过';
      case 'FAILED':
        return '失败';
      default:
        return status;
    }
  }

  statusClass(status: string): string {
    return status ? status.toLowerCase() : '';
  }

  trackByTenant(index: number, region: RegionOverview): string {
    return region.tenantId;
  }
}
