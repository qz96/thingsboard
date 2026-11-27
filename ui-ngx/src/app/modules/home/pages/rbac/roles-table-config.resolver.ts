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

import { Injectable } from '@angular/core';
import {
  DateEntityTableColumn,
  EntityTableColumn,
  EntityTableConfig
} from '@home/models/entity/entities-table-config.models';
import { ActivatedRouteSnapshot } from '@angular/router';
import { Direction } from '@shared/models/page/sort-order';
import { DatePipe } from '@angular/common';
import { TranslateService } from '@ngx-translate/core';
import { MatDialog } from '@angular/material/dialog';
import { Observable } from 'rxjs';
import { RBAC_ROLE_TYPE_PRESET, RbacRole, rbacAuthorityNames } from '@shared/models/rbac.models';
import { RbacService } from '@core/http/rbac.service';
import { RoleDialogComponent, RoleDialogData } from '@home/components/rbac/role-dialog.component';

@Injectable()
export class RolesTableConfigResolver {

  private readonly config: EntityTableConfig<RbacRole> = new EntityTableConfig<RbacRole>();

  constructor(
    private datePipe: DatePipe,
    private rbacService: RbacService,
    private translate: TranslateService,
    private dialog: MatDialog
  ) {
    this.config.selectionEnabled = true;
    this.config.addAsTextButton = true;
    this.config.detailsPanelEnabled = false;
    this.config.tableTitle = this.translate.instant('rbac.roles');

    this.config.entityTranslations = {
      type: 'rbac.role',
      typePlural: 'rbac.roles',
      list: 'rbac.list-of-roles',
      details: 'rbac.role-details',
      add: 'rbac.add-role',
      noEntities: 'rbac.no-roles-text',
      selectedEntities: 'rbac.selected-roles',
      search: 'rbac.search-roles'
    };

    this.config.addDialogStyle = {width: '950px', maxHeight: '100vh'};
    this.config.defaultSortOrder = {property: 'createdTime', direction: Direction.DESC};

    this.config.addEntity = () => this.openDialog(null, true);

    this.config.columns.push(
      new DateEntityTableColumn<RbacRole>('createdTime', 'common.created-time', this.datePipe, '170px'),
      new EntityTableColumn<RbacRole>('name', 'rbac.role-name', '20%'),
      new EntityTableColumn<RbacRole>('baseAuthority', 'rbac.base-authority', '15%',
        entity => this.translate.instant(rbacAuthorityNames.get(entity.baseAuthority) || entity.baseAuthority)),
      new EntityTableColumn<RbacRole>('roleType', 'rbac.role-type', '15%',
        entity => this.translate.instant(entity.roleType === RBAC_ROLE_TYPE_PRESET ? 'rbac.role-type-preset' : 'rbac.role-type-custom')),
      new EntityTableColumn<RbacRole>('status', 'rbac.status', '12%',
        entity => this.translate.instant(entity.status === 1 ? 'rbac.status-enabled' : 'rbac.status-disabled')),
      new EntityTableColumn<RbacRole>('description', 'rbac.role-description', '38%', entity => entity.description)
    );

    this.config.deleteEnabled = entity => entity && entity.roleType !== RBAC_ROLE_TYPE_PRESET;
    this.config.deleteEntityTitle = role => this.translate.instant('rbac.delete-role-title', {roleName: role.name});
    this.config.deleteEntityContent = () => this.translate.instant('rbac.delete-role-text');
    this.config.deleteEntitiesTitle = count => this.translate.instant('rbac.delete-roles-title', {count});
    this.config.deleteEntitiesContent = () => this.translate.instant('rbac.delete-roles-text');

    this.config.deleteEntity = id => this.rbacService.deleteRole(id.id);

    this.config.entitiesFetchFunction = pageLink => this.rbacService.getRoles(pageLink);

    this.config.cellActionDescriptors = this.configureCellActions();

    this.config.handleRowClick = ($event, role) => {
      this.editRole($event, role);
      return true;
    };
  }

  resolve(_route: ActivatedRouteSnapshot): EntityTableConfig<RbacRole> {
    return this.config;
  }

  private configureCellActions(): Array<any> {
    return [
      {
        name: this.translate.instant('action.edit'),
        icon: 'edit',
        isEnabled: () => true,
        onAction: ($event, entity) => this.editRole($event, entity)
      }
    ];
  }

  private editRole($event, role: RbacRole): void {
    $event?.stopPropagation();
    this.openDialog(role, false).subscribe(res => res ? this.config.updateData() : null);
  }

  private openDialog(role: RbacRole, isAdd = false): Observable<RbacRole> {
    return this.dialog.open<RoleDialogComponent, RoleDialogData, RbacRole>(RoleDialogComponent, {
      disableClose: true,
      panelClass: ['tb-dialog', 'tb-fullscreen-dialog'],
      data: {
        isAdd,
        role
      }
    }).afterClosed();
  }

}
