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

import { NgModule } from '@angular/core';
import { CommonModule } from '@angular/common';
import { SharedModule } from '@shared/shared.module';
import { HomeComponentsModule } from '@home/components/home-components.module';
import { PlatformDevicesComponent } from '@home/pages/platform/platform-devices.component';
import { PlatformDeviceDialogComponent } from '@home/pages/platform/platform-device-dialog.component';
import { RuleChainLedgerComponent } from '@home/pages/platform/rule-chain-ledger.component';
import { RuleChainDistributionDialogComponent } from '@home/pages/platform/rule-chain-distribution-dialog.component';
import { CalculatedFieldLedgerComponent } from '@home/pages/platform/calculated-field-ledger.component';
import { CalculatedFieldDetailDialogComponent } from '@home/pages/platform/calculated-field-detail-dialog.component';
import { RegionAccountSelectDialogComponent } from '@home/pages/platform/region-account-select-dialog.component';
import { Sl651StationsComponent } from '@home/pages/platform/sl651-stations.component';
import { Sl651StationDialogComponent } from '@home/pages/platform/sl651-station-dialog.component';
import { PlatformDeviceRoutingModule } from '@home/pages/platform/platform-device-routing.module';

@NgModule({
  declarations: [
    PlatformDevicesComponent,
    PlatformDeviceDialogComponent,
    RuleChainLedgerComponent,
    RuleChainDistributionDialogComponent,
    CalculatedFieldLedgerComponent,
    CalculatedFieldDetailDialogComponent,
    RegionAccountSelectDialogComponent,
    Sl651StationsComponent,
    Sl651StationDialogComponent
  ],
  imports: [
    CommonModule,
    SharedModule,
    HomeComponentsModule,
    PlatformDeviceRoutingModule
  ],
  exports: [
    PlatformDeviceDialogComponent
  ]
})
export class PlatformDeviceModule { }
