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
import { MatDialog } from '@angular/material/dialog';
import { TranslateService } from '@ngx-translate/core';
import { PageComponent } from '@shared/components/page.component';
import { forkJoin } from 'rxjs';
import {
  buildRbacMenuTree,
  RBAC_MENU_TYPE_FOLDER,
  RBAC_MENU_TYPE_PAGE,
  RBAC_STATUS_ENABLED,
  RbacMenu,
  RbacMenuTreeNode
} from '@shared/models/rbac.models';
import { RbacService } from '@core/http/rbac.service';
import { MenuDialogComponent, MenuDialogData } from '@home/components/rbac/menu-dialog.component';
import { DialogService } from '@core/services/dialog.service';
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

  dragged: RbacMenuTreeNode | null = null;
  draggedIds = new Set<string>();
  dropTargetId: string | null = null;   // 移入子级的目标目录
  dropSiblingId: string | null = null;  // 同级排序的目标行
  dropBefore = false;                   // 同级排序：true=插到目标前
  dropMode: 'child' | 'sibling' | null = null;

  loading = true;

  constructor(protected store: Store<AppState>,
              private rbacService: RbacService,
              private translate: TranslateService,
              private dialog: MatDialog,
              private dialogService: DialogService) {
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
      // 默认展开全部目录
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

  // ============ 拖拽移动归属 / 同级排序 ============

  onDragStart(row: MenuTreeRow, $event: DragEvent): void {
    const node = this.findNode(row.menu.id, this.rootNodes);
    this.dragged = node;
    this.draggedIds = new Set(collectIds(node));
    // 允许 HTML5 DnD 且传递数据
    $event.dataTransfer?.setData('text/plain', row.menu.id);
    if ($event.dataTransfer) {
      $event.dataTransfer.effectAllowed = 'move';
    }
  }

  onDragEnd(): void {
    this.dragged = null;
    this.draggedIds.clear();
    this.dropTargetId = null;
    this.dropSiblingId = null;
    this.dropMode = null;
  }

  onDragOver(row: MenuTreeRow, $event: DragEvent): void {
    const mode = this.resolveDropMode(row, $event);
    if (mode !== null) {
      $event.preventDefault();
      this.applyDropIndicator(row, mode);
    }
  }

  onDragLeave(row: MenuTreeRow): void {
    if (this.dropTargetId === row.menu.id || this.dropSiblingId === row.menu.id) {
      this.dropTargetId = null;
      this.dropSiblingId = null;
      this.dropMode = null;
    }
  }

  onDrop(row: MenuTreeRow, $event: DragEvent): void {
    $event.stopPropagation();
    const mode = this.resolveDropMode(row, $event);
    if (mode !== null) {
      $event.preventDefault();
      if (mode === 'child') {
        this.moveMenuToChild(this.dragged, row.menu.id);
      } else {
        this.reorderSibling(this.dragged, row.menu.id, this.dropBefore);
      }
    }
    this.onDragEnd();
  }

  dropToRoot($event: DragEvent): void {
    $event.preventDefault();
    if (this.dragged) {
      this.moveMenuToChild(this.dragged, null);
    }
    this.onDragEnd();
  }

  /**
   * 计算投放模式：
   *  - 目录行三区：上 1/4 插到目标前、下 1/4 插到目标后、中间 1/2 移入为其子级
   *  - 页面行两区：上 1/2 前、下 1/2 后（仅同层级）
   *  - 防环：不能落到自己或自己的后代上；同级排序仅限同一父级
   */
  private resolveDropMode(row: MenuTreeRow, $event: DragEvent): 'child' | 'sibling' | null {
    if (!this.dragged) {
      return null;
    }
    if (row.menu.status === -1 || this.draggedIds.has(row.menu.id)) {
      return null;
    }
    const isFolderRow = row.menu.menuType === RBAC_MENU_TYPE_FOLDER;
    const sameParent = (row.menu.parentId ?? null) === (this.dragged.menu.parentId ?? null);
    let mode: 'child' | 'sibling' | null = null;
    let before = false;
    if (isFolderRow) {
      const ratio = this.pointerRatio($event);
      if (ratio < 0.25) {
        mode = sameParent ? 'sibling' : null;
        before = true;
      } else if (ratio > 0.75) {
        mode = sameParent ? 'sibling' : null;
        before = false;
      } else {
        mode = 'child';
      }
    } else if (sameParent) {
      mode = 'sibling';
      before = this.pointerRatio($event) < 0.5;
    }
    if (mode !== null) {
      this.dropBefore = before;
    }
    return mode;
  }

  private pointerRatio($event: DragEvent): number {
    const el = $event.currentTarget as HTMLElement;
    const rect = el.getBoundingClientRect();
    return ($event.clientY - rect.top) / Math.max(rect.height, 1);
  }

  private applyDropIndicator(row: MenuTreeRow, mode: 'child' | 'sibling'): void {
    this.dropMode = mode;
    if (mode === 'child') {
      this.dropTargetId = row.menu.id;
      this.dropSiblingId = null;
    } else {
      this.dropTargetId = null;
      this.dropSiblingId = row.menu.id;
    }
  }

  /** 移动为指定目录的子菜单（追加到末尾，sortOrder = 兄弟最大 + 1）；parentId 传 null 表示设为顶级 */
  private moveMenuToChild(dragged: RbacMenuTreeNode, newParentId: string | null): void {
    const siblings = newParentId ?
      this.findNode(newParentId, this.rootNodes).children.filter(n => n.menu.id !== dragged.menu.id) :
      this.rootNodes.filter(n => n.menu.id !== dragged.menu.id);
    const maxSort = siblings.reduce((max, n) => Math.max(max, n.menu.sortOrder), 0);
    const updated: RbacMenu = {...dragged.menu, parentId: newParentId, sortOrder: maxSort + 1};
    this.rbacService.saveMenu(updated).subscribe(() => {
      this.notify(this.translate.instant('rbac.menu-moved-success'));
      this.reload();
    });
  }

  /** 同级拖拽排序：把被拖节点插到目标前/后，并对其所在层级整层重排（1..n） */
  private reorderSibling(dragged: RbacMenuTreeNode, targetId: string, before: boolean): void {
    const parentId = dragged.menu.parentId ?? null;
    const siblings = (parentId ?
      this.findNode(parentId, this.rootNodes).children :
      this.rootNodes).filter(n => n.menu.id !== dragged.menu.id);
    const targetIndex = siblings.findIndex(n => n.menu.id === targetId);
    if (targetIndex < 0) {
      return;
    }
    const insertIndex = before ? targetIndex : targetIndex + 1;
    siblings.splice(insertIndex, 0, dragged);
    // 整层重新编号并保存（受影响项）
    const saves = siblings
      .map((node, index) => ({node, sortOrder: index + 1}))
      .filter(item => item.node.menu.sortOrder !== item.sortOrder)
      .map(item => this.rbacService.saveMenu({...item.node.menu, sortOrder: item.sortOrder}));
    if (!saves.length) {
      return;
    }
    forkJoin(saves).subscribe(() => {
      this.notify(this.translate.instant('rbac.menu-sorted-success'));
      this.reload();
    });
  }

  private findNode(id: string, nodes: Array<RbacMenuTreeNode>): RbacMenuTreeNode | null {
    for (const node of nodes) {
      if (node.menu.id === id) {
        return node;
      }
      const found = this.findNode(id, node.children);
      if (found) {
        return found;
      }
    }
    return null;
  }

  // ============ 行操作 ============

  edit(menu: RbacMenu, $event: Event): void {
    $event.stopPropagation();
    this.openDialog(menu, false);
  }

  addMenu(): void {
    this.openDialog(null, true);
  }

  private openDialog(menu: RbacMenu, isAdd: boolean): void {
    this.dialog.open<MenuDialogComponent, MenuDialogData, RbacMenu>(MenuDialogComponent, {
      disableClose: true,
      panelClass: ['tb-dialog', 'tb-fullscreen-dialog'],
      data: {isAdd, menu}
    }).afterClosed().subscribe(res => {
      if (res) {
        this.reload();
      }
    });
  }

  delete(menu: RbacMenu, $event: Event): void {
    $event.stopPropagation();
    const menuName = this.translate.instant(menu.name);
    this.dialogService.confirm(
      this.translate.instant('rbac.delete-menu-title', {menuName}),
      this.translate.instant('rbac.delete-menu-text')
    ).subscribe(confirmed => {
      if (confirmed) {
        this.rbacService.deleteMenu(menu.id).subscribe(() => {
          this.notify(this.translate.instant('rbac.menu-deleted-success'));
          this.reload();
        });
      }
    });
  }

  private notify(message: string): void {
    this.store.dispatch(new ActionNotificationShow({message, type: 'success'}));
  }

}

function collectIds(node: RbacMenuTreeNode, acc: Set<string> = new Set<string>()): Set<string> {
  acc.add(node.menu.id);
  node.children.forEach(child => collectIds(child, acc));
  return acc;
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
