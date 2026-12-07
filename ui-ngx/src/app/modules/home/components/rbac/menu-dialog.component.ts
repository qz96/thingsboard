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

import { Component, Inject } from '@angular/core';
import { DialogComponent } from '@shared/components/dialog.component';
import { Store } from '@ngrx/store';
import { AppState } from '@core/core.state';
import { Router } from '@angular/router';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { FormBuilder, FormGroup, Validators } from '@angular/forms';
import { deepTrim } from '@core/utils';
import {
  RBAC_MENU_TYPE_FOLDER,
  RBAC_MENU_TYPE_PAGE,
  RbacMenu
} from '@shared/models/rbac.models';
import { RbacService } from '@core/http/rbac.service';

export interface MenuDialogData {
  isAdd?: boolean;
  menu?: RbacMenu;
}

@Component({
  standalone: false,
  selector: 'tb-menu-dialog',
  templateUrl: './menu-dialog.component.html'
})
export class MenuDialogComponent extends DialogComponent<MenuDialogComponent, RbacMenu> {

  readonly folderType = RBAC_MENU_TYPE_FOLDER;
  readonly pageType = RBAC_MENU_TYPE_PAGE;

  isAdd = false;
  title: string;

  menuFormGroup: FormGroup;

  folders: Array<RbacMenu> = [];

  constructor(protected store: Store<AppState>,
              protected router: Router,
              protected dialogRef: MatDialogRef<MenuDialogComponent, RbacMenu>,
              @Inject(MAT_DIALOG_DATA) public data: MenuDialogData,
              private fb: FormBuilder,
              private rbacService: RbacService) {
    super(store, router, dialogRef);

    const menu = this.data.menu;
    this.isAdd = !!this.data.isAdd;
    this.title = this.isAdd ? 'rbac.add-menu' : 'rbac.edit-menu';

    this.menuFormGroup = this.fb.group({
      menuId: [{value: menu ? menu.menuId : '', disabled: !this.isAdd},
        [Validators.required, Validators.maxLength(64), Validators.pattern(/^[a-z0-9_]+$/)]],
      name: [menu ? menu.name : '', [Validators.required, Validators.maxLength(255)]],
      path: [menu ? menu.path : '', [Validators.maxLength(255)]],
      icon: [menu ? menu.icon : '', [Validators.maxLength(64)]],
      menuType: [menu ? menu.menuType : RBAC_MENU_TYPE_PAGE, [Validators.required]],
      sortOrder: [menu ? menu.sortOrder : 0, [Validators.required, Validators.min(0)]],
      status: [menu ? menu.status : 1],
      parentId: [menu ? menu.parentId : null]
    });

    this.rbacService.getAllMenus().subscribe(menus => {
      this.folders = menus.filter(m => m.menuType === RBAC_MENU_TYPE_FOLDER && m.status !== -1 &&
        (!menu || m.id !== menu.id));
    });
  }

  cancel(): void {
    this.dialogRef.close(null);
  }

  save(): void {
    if (this.menuFormGroup.invalid) {
      this.menuFormGroup.markAllAsTouched();
      return;
    }
    const value = this.menuFormGroup.getRawValue();
    const menu: RbacMenu = {...this.data.menu, ...value};
    this.rbacService.saveMenu(deepTrim(menu)).subscribe(saved => this.dialogRef.close(saved));
  }

}
