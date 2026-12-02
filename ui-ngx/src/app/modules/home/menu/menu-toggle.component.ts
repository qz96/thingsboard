// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
import { ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, OnInit } from '@angular/core';
import { MenuSection } from '@core/services/menu.models';
import { Router } from '@angular/router';
import { Store } from '@ngrx/store';
import { AppState } from '@core/core.state';
import { ActionPreferencesUpdateOpenedMenuSection } from '@core/auth/auth.actions';

@Component({
    selector: 'tb-menu-toggle',
    templateUrl: './menu-toggle.component.html',
    styleUrls: ['./menu-toggle.component.scss'],
    changeDetection: ChangeDetectionStrategy.OnPush,
    standalone: false
})
export class MenuToggleComponent implements OnInit {

  @Input() section: MenuSection;

  constructor(private router: Router,
              private store: Store<AppState>,
              private cdr: ChangeDetectorRef) {
  }

  ngOnInit() {
  }

  sectionHeight(): string {
    if (this.section.opened) {
      return this.calculateHeight(this.section.pages) + 'px';
    } else {
      return '0px';
    }
  }

  private calculateHeight(pages: Array<MenuSection>): number {
    let height = 0;
    for (const page of pages) {
      height += 40;
      if (page.type === 'toggle' && page.opened) {
        height += this.calculateHeight(page.pages);
      }
    }
    return height;
  }

  toggleSection(event: MouseEvent) {
    event.stopPropagation();
    this.section.opened = !this.section.opened;
    this.cdr.markForCheck();
    this.store.dispatch(new ActionPreferencesUpdateOpenedMenuSection({path: this.section.path, opened: this.section.opened}));
  }

  trackBySectionPages(index: number, section: MenuSection){
    return section.id;
  }
}
