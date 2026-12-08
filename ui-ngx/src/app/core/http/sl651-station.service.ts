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
import { defaultHttpOptionsFromConfig, RequestConfig } from '@core/http/http-utils';

export interface Sl651StationInfo {
  stationCode: string;
  tenantId: string;
  deviceId: string;
  deviceName?: string;
  passwordState: string;
  ipAllowlist?: string;
  echoCapable: number;
  enabled: boolean;
  createdTime: number;
  updatedTime: number;
}

export interface Sl651StationCreateRequest {
  stationCode: string;
  tenantId: string;
  deviceName?: string;
  accessToken?: string;
  password?: number;
  ipAllowlist?: string;
}

@Injectable({
  providedIn: 'root'
})
export class Sl651StationService {

  constructor(private http: HttpClient) {
  }

  public getStations(tenantId: string, search?: string, config?: RequestConfig): Observable<Sl651StationInfo[]> {
    let url = `/api/sl651/stations?tenantId=${encodeURIComponent(tenantId)}`;
    if (search) {
      url += `&search=${encodeURIComponent(search)}`;
    }
    return this.http.get<Sl651StationInfo[]>(url, defaultHttpOptionsFromConfig(config));
  }

  public createStation(request: Sl651StationCreateRequest, config?: RequestConfig): Observable<unknown> {
    return this.http.post('/api/sl651/stations', request, defaultHttpOptionsFromConfig(config));
  }

  public rotatePassword(stationCode: string, password: number, config?: RequestConfig): Observable<void> {
    return this.http.put<void>(`/api/sl651/stations/${encodeURIComponent(stationCode)}/password`,
      {password}, defaultHttpOptionsFromConfig(config));
  }

  public confirmPassword(stationCode: string, config?: RequestConfig): Observable<void> {
    return this.http.post<void>(`/api/sl651/stations/${encodeURIComponent(stationCode)}/password/confirm`,
      null, defaultHttpOptionsFromConfig(config));
  }
}
