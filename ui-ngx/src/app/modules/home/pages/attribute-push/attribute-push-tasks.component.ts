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

import { Component, Inject, OnDestroy, OnInit, ViewChild } from '@angular/core';
import { TranslateService } from '@ngx-translate/core';
import { MAT_DIALOG_DATA, MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatPaginator } from '@angular/material/paginator';
import { MatTableDataSource } from '@angular/material/table';
import { PageEvent } from '@angular/material/paginator';
import { Subject, timer, of } from 'rxjs';
import { switchMap, takeUntil } from 'rxjs/operators';

import { AttributePushService, AttributePushTask } from '@core/http/attribute-push.service';
import { DeviceProfileService } from '@core/http/device-profile.service';
import { PageLink } from '@shared/models/page/page-link';
import { Direction } from '@shared/models/page/sort-order';

@Component({
  standalone: false,
  selector: 'tb-attribute-push-tasks',
  templateUrl: './attribute-push-tasks.component.html',
  styleUrls: ['./attribute-push-tasks.component.scss']
})
export class AttributePushTasksComponent implements OnInit, OnDestroy {

  displayedColumns: Array<string> = ['name', 'scope', 'progress', 'status', 'creator', 'createdTime'];
  dataSource = new MatTableDataSource<AttributePushTask>();

  @ViewChild(MatPaginator) paginator: MatPaginator;

  pageIndex = 0;
  pageSize = 10;
  totalCount = 0;
  textSearch = '';

  private destroy$ = new Subject<void>();

  constructor(private translate: TranslateService,
              private dialog: MatDialog,
              private snackBar: MatSnackBar,
              private attributePushService: AttributePushService) {
  }

  ngOnInit(): void {
    this.loadTasks();
    // 任务进行中时每 3 秒刷新一次列表
    timer(0, 3000).pipe(
      takeUntil(this.destroy$),
      switchMap(() => this.hasRunningTask()
        ? this.attributePushService.listTasks(this.pageLink())
        : of(null))
    ).subscribe((res: any) => {
      if (res) {
        this.dataSource.data = res.data;
        this.totalCount = res.totalElements;
      }
    });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  private hasRunningTask(): boolean {
    return this.dataSource.data.some(t => t.status === 0 || t.status === 1);
  }

  pageLink(): PageLink {
    return new PageLink(this.pageSize, this.pageIndex, this.textSearch,
      new SortOrderClass('createdTime', Direction.DESC));
  }

  loadTasks(): void {
    this.attributePushService.listTasks(this.pageLink())
      .pipe(takeUntil(this.destroy$))
      .subscribe(res => {
        this.dataSource.data = res.data;
        this.totalCount = res.totalElements;
      });
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex = event.pageIndex;
    this.pageSize = event.pageSize;
    this.loadTasks();
  }

  openDetail(task: AttributePushTask): void {
    this.dialog.open(AttributePushTaskDetailDialogComponent, {
      width: '960px',
      maxWidth: '95vw',
      panelClass: ['tb-dialog', 'tb-fullscreen-dialog-gt-sm'],
      data: {taskId: task.id}
    }).afterClosed().subscribe(() => this.loadTasks());
  }

  deleteTask($event: Event, task: AttributePushTask): void {
    $event.stopPropagation();
    this.attributePushService.deleteTask(task.id).subscribe(() => this.loadTasks());
  }

  statusLabel(status: number): string {
    switch (status) {
      case 0: return this.translate.instant('attribute-push.task-pending');
      case 1: return this.translate.instant('attribute-push.task-running');
      case 2: return this.translate.instant('attribute-push.task-done');
      case 3: return this.translate.instant('attribute-push.task-cancelled');
      default: return String(status);
    }
  }

  progressPercent(task: AttributePushTask): number {
    if (!task.totalCnt) {
      return 0;
    }
    return Math.round(((task.successCnt + task.failCnt) / task.totalCnt) * 100);
  }

}

class SortOrderClass {
  constructor(public property: string, public direction: Direction) {
  }
}

/**
 * 任务详情对话框：进度 + 逐设备记录 + 失败重发。
 */
@Component({
  standalone: false,
  selector: 'tb-attribute-push-task-detail-dialog',
  templateUrl: './attribute-push-task-detail-dialog.component.html',
  styleUrls: ['./attribute-push-task-detail.component.scss']
})
export class AttributePushTaskDetailDialogComponent implements OnInit, OnDestroy {

  task: AttributePushTask = null;
  itemStatus: number | null = null;
  profileName = '';

  displayedColumns: Array<string> = ['select', 'deviceName', 'status', 'errorMsg', 'attempts', 'lastTime'];
  items = new MatTableDataSource<any>([]);
  selection = new Set<string>();

  pageIndex = 0;
  pageSize = 20;
  totalCount = 0;

  private destroy$ = new Subject<void>();
  private pollActive = false;

  @ViewChild(MatPaginator) paginator: MatPaginator;

  constructor(@Inject(MAT_DIALOG_DATA) public data: { taskId: string },
              private translate: TranslateService,
              private snackBar: MatSnackBar,
              private deviceProfileService: DeviceProfileService,
              private attributePushService: AttributePushService) {
  }

  ngOnInit(): void {
    this.loadTask();
    this.loadItems();
    // 任务执行中每 3 秒轮询
    timer(0, 3000).pipe(takeUntil(this.destroy$)).subscribe(() => {
      this.attributePushService.getTask(this.data.taskId).subscribe(t => {
        this.task = t;
        if (t.status === 0 || t.status === 1) {
          this.loadItems(true);
        }
      });
    });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  loadTask(): void {
    this.attributePushService.getTask(this.data.taskId)
      .pipe(takeUntil(this.destroy$))
      .subscribe(t => {
        this.task = t;
        const pid: any = t.deviceFilter?.deviceProfileId;
        // deviceProfileId 可能是 {entityType, id} 对象，直接传会拼出 [object Object] 导致 400
        const pidStr = pid && typeof pid === 'object' ? pid.id : pid;
        if (pidStr && !this.profileName) {
          this.deviceProfileService.getDeviceProfileInfo(pidStr)
            .pipe(takeUntil(this.destroy$))
            .subscribe(info => this.profileName = info?.name || '');
        }
      });
  }

  /** 失败原因按当前语言显示：中文环境将已知错误映射为中文，其余原样展示 */
  localizeError(msg?: string): string {
    if (!msg) {
      return '—';
    }
    const lang = this.translate.currentLang || this.translate.defaultLang || '';
    if (lang.startsWith('zh')) {
      if (/no attributes left after onlyKeys filter/i.test(msg)) {
        return this.translate.instant('attribute-push.error-no-attrs-after-only-keys');
      }
      if (/task attributes missing/i.test(msg)) {
        return this.translate.instant('attribute-push.error-attributes-missing');
      }
      if (/timed? ?out|timeout/i.test(msg)) {
        return this.translate.instant('attribute-push.error-timeout');
      }
      if (/connect/i.test(msg)) {
        return this.translate.instant('attribute-push.error-connect');
      }
    }
    return msg;
  }

  loadItems(silent = false): void {
    if (silent && this.pollActive) {
      return;
    }
    this.pollActive = true;
    const link = new PageLink(this.pageSize, this.pageIndex, null, new SortOrderClass('deviceName', Direction.ASC));
    this.attributePushService.listItems(this.data.taskId, link, this.itemStatus === null ? undefined : this.itemStatus)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: res => {
          this.items.data = res.data;
          this.totalCount = res.totalElements;
          this.pollActive = false;
        },
        error: () => this.pollActive = false
      });
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex = event.pageIndex;
    this.pageSize = event.pageSize;
    this.loadItems();
  }

  onStatusFilterChange(): void {
    this.pageIndex = 0;
    this.loadItems();
  }

  toggleSelection(itemId: string, checked: boolean): void {
    if (checked) {
      this.selection.add(itemId);
    } else {
      this.selection.delete(itemId);
    }
  }

  allFailedSelected(): boolean {
    return this.selection.size > 0;
  }

  retryFailed(): void {
    this.attributePushService.retryAllFailed(this.data.taskId).subscribe(() => {
      this.snackBar.open(this.translate.instant('attribute-push.retry-started'), null, {duration: 3000});
      this.loadTask();
      this.loadItems();
    });
  }

  retrySelected(): void {
    const ids = Array.from(this.selection);
    if (!ids.length) {
      return;
    }
    this.attributePushService.retryDevices(this.data.taskId, ids).subscribe(() => {
      this.snackBar.open(this.translate.instant('attribute-push.retry-started'), null, {duration: 3000});
      this.selection.clear();
      this.loadTask();
      this.loadItems();
    });
  }

  taskTag(status: number): { label: string } {
    switch (status) {
      case 0: return {label: this.translate.instant('attribute-push.task-pending')};
      case 1: return {label: this.translate.instant('attribute-push.task-running')};
      case 2: return {label: this.translate.instant('attribute-push.task-done')};
      case 3: return {label: this.translate.instant('attribute-push.task-cancelled')};
      default: return {label: String(status)};
    }
  }

  itemTag(status: number): { label: string } {
    switch (status) {
      case 0: return {label: this.translate.instant('attribute-push.item-pending')};
      case 1: return {label: this.translate.instant('attribute-push.item-running')};
      case 2: return {label: this.translate.instant('attribute-push.item-success')};
      case 3: return {label: this.translate.instant('attribute-push.item-failed')};
      default: return {label: String(status)};
    }
  }

  itemStatusLabel(status: number): string {
    switch (status) {
      case 0: return this.translate.instant('attribute-push.item-pending');
      case 1: return this.translate.instant('attribute-push.item-running');
      case 2: return this.translate.instant('attribute-push.item-success');
      case 3: return this.translate.instant('attribute-push.item-failed');
      default: return String(status);
    }
  }

  progressPercent(task: AttributePushTask): number {
    if (!task.totalCnt) {
      return 0;
    }
    return Math.round(((task.successCnt + task.failCnt) / task.totalCnt) * 100);
  }

}
