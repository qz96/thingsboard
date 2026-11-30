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

import { Component, OnDestroy, OnInit } from '@angular/core';
import { PageEvent } from '@angular/material/paginator';
import { select, Store } from '@ngrx/store';
import { AppState } from '@core/core.state';
import { selectAuthUser } from '@core/auth/auth.selectors';
import { UserService } from '@core/http/user.service';
import { PageLink } from '@shared/models/page/page-link';
import { User } from '@shared/models/user.model';
import { Subject } from 'rxjs';
import { debounceTime, distinctUntilChanged, take, takeUntil } from 'rxjs/operators';

@Component({
  standalone: false,
  selector: 'tb-region-admins',
  templateUrl: './region-admins.component.html',
  styleUrls: ['./region-admins.component.scss']
})
export class RegionAdminsComponent implements OnInit, OnDestroy {

  admins: User[] = [];
  totalElements = 0;
  pageIndex = 0;
  pageSize = 10;
  textSearch = '';
  loading = false;

  displayedColumns = ['email', 'firstName', 'lastName', 'createdTime'];

  private tenantId: string;
  private readonly destroy$ = new Subject<void>();
  private readonly searchSubject = new Subject<string>();

  constructor(private store: Store<AppState>,
              private userService: UserService) {
  }

  ngOnInit(): void {
    this.searchSubject.pipe(
      debounceTime(300),
      distinctUntilChanged(),
      takeUntil(this.destroy$)
    ).subscribe((value: string) => {
      this.textSearch = value;
      this.pageIndex = 0;
      this.loadAdmins();
    });
    this.store.pipe(select(selectAuthUser), take(1)).subscribe((user) => {
      this.tenantId = user?.tenantId;
      this.loadAdmins();
    });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  loadAdmins(): void {
    if (!this.tenantId) {
      return;
    }
    this.loading = true;
    const pageLink = new PageLink(this.pageSize, this.pageIndex, this.textSearch || null);
    this.userService.getTenantAdmins(this.tenantId, pageLink).subscribe({
      next: (pageData) => {
        this.admins = pageData.data;
        this.totalElements = pageData.totalElements;
        this.loading = false;
      },
      error: () => {
        this.loading = false;
      }
    });
  }

  onSearch(value: string): void {
    this.searchSubject.next(value || '');
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex = event.pageIndex;
    this.pageSize = event.pageSize;
    this.loadAdmins();
  }

  /** 水务侧用户 ID：SSO 开通的账号记录在 additionalInfo.waterUserId，便于与排水平台账号对照 */
  waterUserId(admin: User): string | null {
    const info = admin?.additionalInfo as Record<string, unknown> | undefined;
    const value = info ? info['waterUserId'] : null;
    return value != null ? String(value) : null;
  }

  trackById(_index: number, admin: User): string {
    return admin.id.id;
  }

}
