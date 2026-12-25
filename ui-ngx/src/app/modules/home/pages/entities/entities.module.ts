// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
import { NgModule } from '@angular/core';
import { CommonModule } from '@angular/common';
import { SharedModule } from '@shared/shared.module';
import { EntitiesRoutingModule } from '@home/pages/entities/entities-routing.module';
import { AttributePushModule } from '@home/pages/attribute-push/attribute-push.module';

@NgModule({
  declarations: [],
  imports: [
    CommonModule,
    SharedModule,
    EntitiesRoutingModule,
    AttributePushModule
  ]
})
export class EntitiesModule { }
