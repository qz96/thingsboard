// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
import { Injectable } from '@angular/core';
import { select, Store } from '@ngrx/store';
import { AppState } from '../core.state';
import { getCurrentOpenedMenuSections, selectAuth, selectIsAuthenticated } from '../auth/auth.selectors';
import { filter, map, take } from 'rxjs/operators';
import {
  applyBackendMenuVisibility,
  buildUserHome,
  buildUserMenu,
  HomeSection,
  MenuId,
  MenuSection
} from '@core/services/menu.models';
import { Observable, ReplaySubject, Subject } from 'rxjs';
import { AuthState } from '@core/auth/auth.models';
import { NavigationEnd, Router } from '@angular/router';
import { RbacService } from '@core/http/rbac.service';
import { ActionPreferencesUpdateOpenedMenuSection } from '@core/auth/auth.actions';

@Injectable({
  providedIn: 'root'
})
export class MenuService {

  private currentMenuSections: Array<MenuSection>;
  private menuSections$: Subject<Array<MenuSection>> = new ReplaySubject<Array<MenuSection>>(1);
  private homeSections$: Subject<Array<HomeSection>> = new ReplaySubject<Array<HomeSection>>(1);
  private availableMenuSections$: Subject<Array<MenuSection>> = new ReplaySubject<Array<MenuSection>>(1);
  private availableMenuLinks$ = this.menuSections$.pipe(
    map((items) => this.allMenuLinks(items))
  );
  private menuStateChanged$: Subject<void> = new Subject<void>();

  constructor(private store: Store<AppState>,
              private router: Router,
              private rbacService: RbacService) {
    this.store.pipe(select(selectIsAuthenticated)).subscribe(
      (authenticated: boolean) => {
        if (authenticated) {
          this.buildMenu();
        }
      }
    );
    this.router.events.pipe(filter(event => event instanceof NavigationEnd)).subscribe(
      () => {
        this.updateOpenedMenuSections();
      }
    );
  }

  private buildMenu() {
    this.store.pipe(select(selectAuth), take(1)).subscribe(
      (authState: AuthState) => {
        if (authState.authUser) {
          // 菜单结构按 Authority 硬编码，展示/隐藏由后端 tb_menu 统一控制
          const sections = buildUserMenu(authState);
          this.rbacService.getUserMenuInfo().subscribe({
            next: menus => this.publishUserMenu(authState, applyBackendMenuVisibility(sections, menus)),
            error: () => this.publishUserMenu(authState, sections)
          });
        }
      }
    );
  }

  private publishUserMenu(authState: AuthState, sections: Array<MenuSection>) {
    this.currentMenuSections = sections;
    this.updateOpenedMenuSections();
    this.menuSections$.next(this.currentMenuSections);
    const availableMenuSections = this.allMenuSections(this.currentMenuSections);
    this.availableMenuSections$.next(availableMenuSections);
    const homeSections = buildUserHome(authState, availableMenuSections);
    this.homeSections$.next(homeSections);
  }

  private updateOpenedMenuSections() {
    const url = this.router.url;
    const openedMenuSections = getCurrentOpenedMenuSections(this.store);
    if (this.currentMenuSections?.length) {
      this.allMenuSections(this.currentMenuSections).filter(section => section.type === 'toggle' &&
        this.sectionContainsUrl(section, url, openedMenuSections)).forEach(
        section => section.opened = true
      );
    }
  }

  private sectionContainsUrl(section: MenuSection, url: string, openedMenuSections: string[]): boolean {
    if (url.startsWith(section.path) || openedMenuSections.includes(section.path)) {
      return true;
    }
    return !!section.pages?.some(page => this.sectionContainsUrl(page, url, openedMenuSections));
  }

  /**
   * 点击叶子菜单时，收起同一层级及祖先层级中除当前路径外的其他目录，
   * 并递归收起这些目录的子、孙级目录。
   */
  public collapseSiblingSections(link: MenuSection): void {
    if (!this.currentMenuSections?.length) {
      return;
    }
    const ancestorPath = this.findAncestorPath(this.currentMenuSections, link);
    if (ancestorPath === null) {
      return;
    }
    const chain = [...ancestorPath, link];
    const collapsedPaths: string[] = [];
    const collapseSection = (section: MenuSection): void => {
      if (section.type === 'toggle') {
        if (section.opened) {
          section.opened = false;
          collapsedPaths.push(section.path);
        }
        section.pages?.forEach(collapseSection);
      }
    };
    chain.forEach((node, index) => {
      const siblings = index === 0 ? this.currentMenuSections : (chain[index - 1].pages || []);
      siblings.forEach(sibling => {
        if (sibling !== node) {
          collapseSection(sibling);
        }
      });
    });
    if (!collapsedPaths.length) {
      return;
    }
    const openedMenuSections = getCurrentOpenedMenuSections(this.store) || [];
    collapsedPaths.filter(path => openedMenuSections.includes(path)).forEach(path => {
      this.store.dispatch(new ActionPreferencesUpdateOpenedMenuSection({path, opened: false}));
    });
    this.menuStateChanged$.next();
  }

  private findAncestorPath(sections: Array<MenuSection>, target: MenuSection): Array<MenuSection> | null {
    for (const section of sections) {
      if (section === target) {
        return [];
      }
      if (section.pages?.length) {
        const childPath = this.findAncestorPath(section.pages, target);
        if (childPath !== null) {
          return [section, ...childPath];
        }
      }
    }
    return null;
  }

  public menuStateChanged(): Observable<void> {
    return this.menuStateChanged$;
  }

  private allMenuLinks(sections: Array<MenuSection>): Array<MenuSection> {
    const result: Array<MenuSection> = [];
    for (const section of sections) {
      if (section.type === 'link') {
        result.push(section);
      }
      if (section.pages && section.pages.length) {
        result.push(...this.allMenuLinks(section.pages));
      }
    }
    return result;
  }

  private allMenuSections(sections: Array<MenuSection>): Array<MenuSection> {
    const result: Array<MenuSection> = [];
    for (const section of sections) {
      result.push(section);
      if (section.pages && section.pages.length) {
        result.push(...this.allMenuSections(section.pages));
      }
    }
    return result;
  }

  public menuSections(): Observable<Array<MenuSection>> {
    return this.menuSections$;
  }

  public homeSections(): Observable<Array<HomeSection>> {
    return this.homeSections$;
  }

  public availableMenuLinks(): Observable<Array<MenuSection>> {
    return this.availableMenuLinks$;
  }

  public availableMenuSections(): Observable<Array<MenuSection>> {
    return this.availableMenuSections$;
  }

  public menuLinkById(id: MenuId | string): Observable<MenuSection | undefined> {
    return this.availableMenuLinks$.pipe(
      map((links) => links.find(link => link.id === id))
    );
  }

  public menuLinksByIds(ids: string[]): Observable<Array<MenuSection>> {
    return this.availableMenuLinks$.pipe(
      map((links) => links.filter(link => ids.includes(link.id)).sort((a, b) => {
        const i1 = ids.indexOf(a.id);
        const i2 = ids.indexOf(b.id);
        return i1 - i2;
      }))
    );
  }

}
