// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
import { NgModule } from '@angular/core';
import { CommonModule } from '@angular/common';
import { SharedModule } from '@shared/shared.module';
import { AttributePushRoutingModule } from './attribute-push-routing.module';
import { AttributePushPageComponent } from './attribute-push.component';
import { AttributePushCreateComponent } from './attribute-push-create.component';
import { AttributePushTasksComponent } from './attribute-push-tasks.component';
import { AttributePushTaskDetailDialogComponent } from './attribute-push-tasks.component';

@NgModule({
  declarations: [
    AttributePushPageComponent,
    AttributePushCreateComponent,
    AttributePushTasksComponent,
    AttributePushTaskDetailDialogComponent
  ],
  imports: [
    CommonModule,
    SharedModule,
    AttributePushRoutingModule
  ]
})
export class AttributePushModule {
}
