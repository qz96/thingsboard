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

import { Component, OnInit } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { PlatformDeviceService } from '@core/http/platform-device.service';
import { Sl651StationInfo, Sl651StationService } from '@core/http/sl651-station.service';
import { RegionOverview } from '@shared/models/platform.models';
import {
  Sl651StationDialogComponent,
  Sl651StationDialogData
} from '@home/pages/platform/sl651-station-dialog.component';

@Component({
  standalone: false,
  selector: 'tb-sl651-stations',
  templateUrl: './sl651-stations.component.html',
  styleUrls: ['./rule-chain-ledger.component.scss']
})
export class Sl651StationsComponent implements OnInit {

  regions: Array<RegionOverview> = [];
  selectedTenantId: string = null;
  searchText = '';
  stations: Array<Sl651StationInfo> = [];
  loading = false;

  displayedColumns = ['stationCode', 'deviceName', 'passwordState', 'ipAllowlist',
    'echoCapable', 'enabled', 'updatedTime', 'actions'];

  constructor(private platformDeviceService: PlatformDeviceService,
              private stationService: Sl651StationService,
              private dialog: MatDialog,
              private snackBar: MatSnackBar) {
  }

  ngOnInit(): void {
    this.platformDeviceService.getRegions().subscribe((regions) => {
      this.regions = regions;
      if (regions.length > 0) {
        this.selectedTenantId = regions[0].tenantId;
        this.loadStations();
      }
    });
  }

  loadStations(): void {
    if (!this.selectedTenantId) {
      this.stations = [];
      return;
    }
    this.loading = true;
    this.stationService.getStations(this.selectedTenantId, this.searchText || undefined).subscribe({
      next: (stations) => {
        this.stations = stations;
        this.loading = false;
      },
      error: () => {
        this.loading = false;
      }
    });
  }

  onRegionChange(): void {
    this.loadStations();
  }

  onSearch(value: string): void {
    this.searchText = value || '';
    this.loadStations();
  }

  openCreate(): void {
    if (!this.selectedTenantId) {
      return;
    }
    this.dialog.open<Sl651StationDialogComponent, Sl651StationDialogData, boolean>(
      Sl651StationDialogComponent,
      {
        width: '520px',
        maxWidth: '95vw',
        data: {mode: 'create', tenantId: this.selectedTenantId}
      }
    ).afterClosed().subscribe((changed) => {
      if (changed) {
        this.loadStations();
      }
    });
  }

  openPassword(station: Sl651StationInfo): void {
    this.dialog.open<Sl651StationDialogComponent, Sl651StationDialogData, boolean>(
      Sl651StationDialogComponent,
      {
        width: '420px',
        maxWidth: '95vw',
        data: {mode: 'password', tenantId: this.selectedTenantId, station}
      }
    ).afterClosed().subscribe((changed) => {
      if (changed) {
        this.loadStations();
      }
    });
  }

  confirmPassword(station: Sl651StationInfo): void {
    this.stationService.confirmPassword(station.stationCode).subscribe({
      next: () => {
        this.snackBar.open('密码轮换已确认', null, {duration: 3000});
        this.loadStations();
      },
      error: (e) => {
        this.snackBar.open(e?.error?.message || '确认失败', null, {duration: 5000});
      }
    });
  }

  stateText(state: string): string {
    if (state === 'ACTIVE') {
      return '已配置';
    }
    if (state === 'ROTATING') {
      return '轮换中';
    }
    return '待配置';
  }

  echoText(value: number): string {
    return value === 1 ? '支持' : value === 2 ? '不支持' : '未知';
  }

  formatTime(value: number): string {
    return value ? new Date(value).toLocaleString('zh-CN') : '—';
  }

  trackByStation(index: number, station: Sl651StationInfo): string {
    return station.stationCode;
  }
}
