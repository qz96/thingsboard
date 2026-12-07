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
import { Store } from '@ngrx/store';
import { AppState } from '@core/core.state';
import { TranslateService } from '@ngx-translate/core';
import { PageComponent } from '@shared/components/page.component';
import {
  buildRbacMenuTree,
  RBAC_MENU_TYPE_FOLDER,
  RBAC_MENU_TYPE_PAGE,
  RbacMenu,
  RbacMenuTreeNode
} from '@shared/models/rbac.models';
import { RbacService } from '@core/http/rbac.service';
import { ActionNotificationShow } from '@core/notification/notification.actions';

interface MenuTreeRow {
  menu: RbacMenu;
  label: string;
  level: number;
  hasChildren: boolean;
  childCount: number;
}

@Component({
  standalone: false,
  selector: 'tb-menu-tree-table',
  templateUrl: './menu-tree-table.component.html',
  styleUrls: ['./menu-tree-table.component.scss']
})
export class MenuTreeTableComponent extends PageComponent implements OnInit {

  readonly folderType = RBAC_MENU_TYPE_FOLDER;
  readonly pageType = RBAC_MENU_TYPE_PAGE;

  rootNodes: Array<RbacMenuTreeNode> = [];
  flatRows: Array<MenuTreeRow> = [];

  expanded = new Set<string>();

  loading = true;

  constructor(protected store: Store<AppState>,
              private rbacService: RbacService,
              private translate: TranslateService) {
    super(store);
  }

  ngOnInit(): void {
    this.reload();
  }

  trackByMenuId(_index: number, row: MenuTreeRow): string {
    return row.menu.id;
  }

  reload(): void {
    this.loading = true;
    this.rbacService.getAllMenus().subscribe(menus => {
      const active = menus.filter(menu => menu.status !== -1);
      this.rootNodes = buildRbacMenuTree(active, key => this.translate.instant(key) || key);
      this.expanded = new Set(collectFolderIds(this.rootNodes));
      this.flatten();
      this.loading = false;
    });
  }

  private flatten(): void {
    const rows: Array<MenuTreeRow> = [];
    const walk = (nodes: Array<RbacMenuTreeNode>, level: number) => {
      for (const node of nodes) {
        rows.push({
          menu: node.menu,
          label: node.label,
          level,
          hasChildren: node.children.length > 0,
          childCount: node.children.length
        });
        if (this.expanded.has(node.menu.id)) {
          walk(node.children, level + 1);
        }
      }
    };
    walk(this.rootNodes, 0);
    this.flatRows = rows;
  }

  toggle(nodeId: string): void {
    if (this.expanded.has(nodeId)) {
      this.expanded.delete(nodeId);
    } else {
      this.expanded.add(nodeId);
    }
    this.flatten();
  }

  toggleStatus(row: MenuTreeRow, $event: Event): void {
    $event.stopPropagation();
    const status = row.menu.status === 1 ? 0 : 1;
    this.rbacService.updateMenuStatus(row.menu.id, status).subscribe(() => {
      this.reload();
      this.store.dispatch(new ActionNotificationShow({
        message: this.translate.instant('rbac.menu-status-updated-success'),
        type: 'success'
      }));
    });
  }

}

function collectFolderIds(nodes: Array<RbacMenuTreeNode>, acc: Set<string> = new Set<string>()): Set<string> {
  nodes.forEach(node => {
    if (node.menu.menuType === RBAC_MENU_TYPE_FOLDER && node.children.length) {
      acc.add(node.menu.id);
    }
    collectFolderIds(node.children, acc);
  });
  return acc;
}
