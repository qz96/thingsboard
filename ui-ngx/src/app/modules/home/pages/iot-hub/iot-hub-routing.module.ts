// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
import { NgModule } from '@angular/core';
import { RouterModule, Routes } from '@angular/router';

// IoT Hub 功能已下线：菜单入口、首页推荐块、安装市场页面统一移除。
// 直接访问 /iot-hub 及其子路径时重定向回首页，避免历史链接落到空白页。
const routes: Routes = [
  {
    path: 'iot-hub',
    redirectTo: '/home',
    pathMatch: 'prefix'
  }
];

@NgModule({
  imports: [RouterModule.forChild(routes)],
  exports: [RouterModule]
})
export class IotHubRoutingModule { }
