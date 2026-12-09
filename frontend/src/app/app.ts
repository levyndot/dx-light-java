import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { LightStore } from './core/light.store';
import { Mode } from './core/models';
import { ToastService } from './core/toast.service';

const MODE_LABELS: Record<Mode, string> = {
  SYNC: 'Synchro écran',
  STATIC: 'Couleur fixe',
  OFF: 'Éteint',
  DAYLIGHT: 'Lumière du jour',
  LAYOUT_TEST: 'Test de disposition',
};

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  protected readonly store = inject(LightStore);
  protected readonly toasts = inject(ToastService);

  protected readonly nav = [
    { path: '/accueil', label: 'Accueil', icon: '◐' },
    { path: '/lumiere-du-jour', label: 'Lumière du jour', icon: '☀' },
    { path: '/synchro', label: 'Synchro & couleurs', icon: '◧' },
    { path: '/disposition', label: 'Disposition', icon: '▭' },
    { path: '/configuration', label: 'Configuration', icon: '⚙' },
  ];

  protected readonly modeLabel = computed(() => {
    const mode = this.store.mode();
    return mode ? MODE_LABELS[mode] : '…';
  });
}
