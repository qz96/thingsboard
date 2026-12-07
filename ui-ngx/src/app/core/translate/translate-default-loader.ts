// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
import { TranslateLoader, TranslationObject } from '@ngx-translate/core';
import { Observable } from 'rxjs';
import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class TranslateDefaultLoader implements TranslateLoader {

  constructor(private http: HttpClient) {

  }

  getTranslation(lang: string): Observable<TranslationObject> {
    // locale JSON 无内容 hash，浏览器启发式缓存会长期命中旧文件导致新增 i18n key 不生效，
    // 加时间戳 query 强制每次页面加载拉取最新语言包
    return this.http.get<TranslationObject>(`/assets/locale/locale.constant-${lang}.json?v=${Date.now()}`);
  }
}
