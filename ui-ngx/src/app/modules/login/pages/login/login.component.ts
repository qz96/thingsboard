// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
import { Component, OnDestroy, OnInit, Inject } from '@angular/core';
import { AuthService } from '@core/auth/auth.service';
import { UntypedFormBuilder, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Constants } from '@shared/models/constants';
import { Router } from '@angular/router';
import { OAuth2ClientLoginInfo } from '@shared/models/oauth2.models';
import { environment as env } from '@env/environment';
import { TranslateService } from '@ngx-translate/core';
import { updateUserLang } from '@core/settings/settings.utils';
import { DOCUMENT } from '@angular/common';
import { Subject } from 'rxjs';
import { takeUntil, finalize } from 'rxjs/operators';
import { AndroidAppService } from '@core/http/android-app.service';
import { AndroidAppDisplay } from '@shared/models/android-app.models';
import { PageComponent } from '@shared/components/page.component';

@Component({
    selector: 'tb-login',
    templateUrl: './login.component.html',
    styleUrls: ['./login.component.scss'],
    standalone: false
})
export class LoginComponent extends PageComponent implements OnInit, OnDestroy {

  passwordViolation = false;
  currentLang: string;
  languageList = env.supportedLangs;

  appDisplays: AndroidAppDisplay[] = [];
  isLoading = false;

  loginFormGroup = this.fb.group({
    username: ['', [Validators.required]],
    password: ['']
  });
  oauth2Clients: Array<OAuth2ClientLoginInfo> = null;

  private destroy$ = new Subject<void>();

  private langDisplayNames: { [key: string]: string } = {
    'zh_CN': '中文',
    'en_US': 'English',
    'zh_TW': '繁體中文'
  };

  constructor(private authService: AuthService,
              public fb: UntypedFormBuilder,
              private router: Router,
              private translate: TranslateService,
              private androidAppService: AndroidAppService,
              @Inject(DOCUMENT) private document: Document) {
    super();
    this.currentLang = this.translate.currentLang || env.defaultLang;
  }

  ngOnInit() {
    this.oauth2Clients = this.authService.oauth2Clients;
    this.androidAppService.getAndroidAppDisplaysForHome()
      .pipe(takeUntil(this.destroy$))
      .subscribe((displays: AndroidAppDisplay[]) => {
        this.appDisplays = displays ?? [];
      });
  }

  ngOnDestroy(): void {
    super.ngOnDestroy();
    this.destroy$.next();
    this.destroy$.complete();
  }

  getLangDisplayName(lang: string): string {
    return this.langDisplayNames[lang] || lang;
  }

  changeLanguage(lang: string): void {
    this.currentLang = lang;
    updateUserLang(this.translate, this.document, lang).subscribe();
  }

  login(): void {
    if (this.loginFormGroup.valid) {
      this.isLoading = true;
      this.authService.login(this.loginFormGroup.value).pipe(
        finalize(() => {this.isLoading = false;})
      ).subscribe({
        error: (error: HttpErrorResponse) => {
          if (error && error.error && error.error.errorCode) {
            if (error.error.errorCode === Constants.serverErrorCode.credentialsExpired) {
              this.router.navigateByUrl(`login/resetExpiredPassword?resetToken=${error.error.resetToken}`);
            } else if (error.error.errorCode === Constants.serverErrorCode.passwordViolation) {
              this.passwordViolation = true;
            }
          }
        }
      });
    } else {
      this.loginFormGroup.markAllAsTouched();
    }
  }

  getOAuth2Uri(oauth2Client: OAuth2ClientLoginInfo): string {
    let result = "";
    if (this.authService.redirectUrl) {
      result += "?prevUri=" + encodeURIComponent(this.authService.redirectUrl);
    }
    return oauth2Client.url + result;
  }
}
