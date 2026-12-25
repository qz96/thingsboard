// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
import { NgModule } from '@angular/core';
import { RouterModule, Routes } from '@angular/router';

import { Authority } from '@shared/models/authority.enum';
import { MenuId } from '@core/services/menu.models';
import { AttributePushPageComponent } from './attribute-push.component';

const routes: Routes = [
  {
    path: 'device-config-push',
    component: AttributePushPageComponent,
    data: {
      breadcrumb: {
        menuId: MenuId.device_config_push
      },
      auth: [Authority.TENANT_ADMIN],
      title: '设备配置下发'
    }
  }
];

export const attributePushRoutes: Routes = routes;

@NgModule({
  imports: [RouterModule.forChild(routes)],
  exports: [RouterModule]
})
export class AttributePushRoutingModule {
}
