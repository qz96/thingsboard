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
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { PageData } from '@shared/models/page/page-data';
import { PageLink } from '@shared/models/page/page-link';
import { defaultHttpOptionsFromConfig, RequestConfig } from '@core/http/http-utils';

export interface AttributePushDeviceFilter {
  deviceProfileId?: string;
  customerId?: string;
  type?: string;
  active?: boolean;
  textSearch?: string;
}

export interface AttributePushDeviceBrief {
  id: string;
  name: string;
}

export interface AttributePushPreviewResult {
  totalCnt: number;
  devices: Array<AttributePushDeviceBrief>;
}

export interface AttributePushDeviceRow {
  id: string;
  name: string;
  label?: string;
  active: boolean;
  deviceProfileName?: string;
}

export interface CreateAttributePushTaskRequest {
  name?: string;
  scope: 'SHARED_SCOPE' | 'SERVER_SCOPE';
  attributes: Record<string, unknown>;
  deviceFilter: AttributePushDeviceFilter;
  onlyKeys?: Array<string>;
  autoIncVersion?: boolean;
}

export interface AttributePushTask {
  id: string;
  tenantId: string;
  name: string;
  scope: 'SHARED_SCOPE' | 'SERVER_SCOPE';
  attributes: Record<string, unknown>;
  deviceFilter: AttributePushDeviceFilter;
  onlyKeys?: Array<string>;
  autoIncVersion: boolean;
  totalCnt: number;
  successCnt: number;
  failCnt: number;
  /** 任务状态：0=待执行 1=执行中 2=已完成 3=已取消 */
  status: number;
  creator?: string;
  createdTime: number;
  updatedTime?: number;
}

export interface AttributePushTaskItem {
  id: string;
  taskId: string;
  deviceId: string;
  deviceName?: string;
  /** 状态：0=待执行 1=执行中 2=成功 3=失败 */
  status: number;
  errorMsg?: string;
  attempts: number;
  createdTime: number;
  lastTime?: number;
}

@Injectable({
  providedIn: 'root'
})
export class AttributePushService {

  constructor(private http: HttpClient) {
  }

  public preview(filter: AttributePushDeviceFilter, sampleLimit = 20, config?: RequestConfig): Observable<AttributePushPreviewResult> {
    return this.http.post<AttributePushPreviewResult>(
      `/api/attributePush/preview?sampleLimit=${sampleLimit}`, filter, defaultHttpOptionsFromConfig(config));
  }

  /** 分页查询命中设备列表（page 从 1 开始） */
  public previewDevices(filter: AttributePushDeviceFilter, page: number, pageSize: number,
                        config?: RequestConfig): Observable<PageData<AttributePushDeviceRow>> {
    return this.http.post<PageData<AttributePushDeviceRow>>(
      `/api/attributePush/preview/devices?page=${page}&pageSize=${pageSize}`, filter, defaultHttpOptionsFromConfig(config));
  }

  public createTask(request: CreateAttributePushTaskRequest, config?: RequestConfig): Observable<AttributePushTask> {
    return this.http.post<AttributePushTask>('/api/attributePush/task', request, defaultHttpOptionsFromConfig(config));
  }

  public listTasks(pageLink: PageLink, config?: RequestConfig): Observable<PageData<AttributePushTask>> {
    return this.http.get<PageData<AttributePushTask>>(`/api/attributePush/tasks${pageLink.toQuery()}`,
      defaultHttpOptionsFromConfig(config));
  }

  public getTask(taskId: string, config?: RequestConfig): Observable<AttributePushTask> {
    return this.http.get<AttributePushTask>(`/api/attributePush/task/${taskId}`, defaultHttpOptionsFromConfig(config));
  }

  public listItems(taskId: string, pageLink: PageLink, status?: number, config?: RequestConfig): Observable<PageData<AttributePushTaskItem>> {
    let url = `/api/attributePush/task/${taskId}/items${pageLink.toQuery()}`;
    if (status !== undefined && status !== null) {
      url += `&status=${status}`;
    }
    return this.http.get<PageData<AttributePushTaskItem>>(url, defaultHttpOptionsFromConfig(config));
  }

  public retryAllFailed(taskId: string, config?: RequestConfig): Observable<AttributePushTask> {
    return this.http.post<AttributePushTask>(`/api/attributePush/task/${taskId}/retry`, null, defaultHttpOptionsFromConfig(config));
  }

  public retryDevices(taskId: string, itemIds: Array<string>, config?: RequestConfig): Observable<AttributePushTask> {
    return this.http.post<AttributePushTask>(`/api/attributePush/task/${taskId}/retryDevices`,
      itemIds, defaultHttpOptionsFromConfig(config));
  }

  public deleteTask(taskId: string, config?: RequestConfig): Observable<void> {
    return this.http.delete<void>(`/api/attributePush/task/${taskId}`, defaultHttpOptionsFromConfig(config));
  }

}
