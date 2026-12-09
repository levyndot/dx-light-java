import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'accueil' },
  {
    path: 'accueil',
    title: 'DX Light – Accueil',
    loadComponent: () => import('./pages/home/home.page').then((m) => m.HomePage),
  },
  {
    path: 'lumiere-du-jour',
    title: 'DX Light – Lumière du jour',
    loadComponent: () => import('./pages/daylight/daylight.page').then((m) => m.DaylightPage),
  },
  {
    path: 'synchro',
    title: 'DX Light – Synchro & couleurs',
    loadComponent: () => import('./pages/sync/sync.page').then((m) => m.SyncPage),
  },
  {
    path: 'disposition',
    title: 'DX Light – Disposition',
    loadComponent: () => import('./pages/layout/layout.page').then((m) => m.LayoutPage),
  },
  {
    path: 'configuration',
    title: 'DX Light – Configuration',
    loadComponent: () => import('./pages/settings/settings.page').then((m) => m.SettingsPage),
  },
  { path: '**', redirectTo: 'accueil' },
];
