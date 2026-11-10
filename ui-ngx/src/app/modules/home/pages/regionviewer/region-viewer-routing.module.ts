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
import { RouterModule, Routes } from '@angular/router';
import { Authority } from '@shared/models/authority.enum';
import { MenuId } from '@core/services/menu.models';
import { RegionViewersComponent } from '@home/pages/regionviewer/region-viewers.component';
import { RegionAdminsComponent } from '@home/pages/regionviewer/region-admins.component';

const routes: Routes = [
  {
    path: 'region-users/admins',
    component: RegionAdminsComponent,
    data: {
      breadcrumb: {
        menuId: MenuId.region_admins
      },
      auth: [Authority.TENANT_ADMIN],
      title: 'region-admin.title'
    }
  },
  {
    path: 'region-viewers',
    component: RegionViewersComponent,
    data: {
      breadcrumb: {
        menuId: MenuId.region_viewers
      },
      auth: [Authority.TENANT_ADMIN],
      title: 'region-viewer.title'
    }
  }
];

@NgModule({
  imports: [RouterModule.forChild(routes)],
  exports: [RouterModule]
})
export class RegionViewerRoutingModule { }
