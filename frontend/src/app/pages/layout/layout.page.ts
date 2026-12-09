import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';

import { LightStore } from '../../core/light.store';
import { Corner, Direction, LayoutConfig } from '../../core/models';
import { SliderFieldComponent } from '../../shared/slider-field.component';
import { StripPreviewComponent } from '../../shared/strip-preview.component';

/** Disposition physique du ruban derrière l'écran. */
@Component({
  selector: 'app-layout-page',
  imports: [StripPreviewComponent, SliderFieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './layout.page.html',
  styleUrl: './layout.page.scss',
})
export class LayoutPage {
  protected readonly store = inject(LightStore);

  protected readonly corners: { value: Corner; label: string }[] = [
    { value: 'TOP_LEFT', label: 'Haut gauche' },
    { value: 'TOP_RIGHT', label: 'Haut droite' },
    { value: 'BOTTOM_LEFT', label: 'Bas gauche' },
    { value: 'BOTTOM_RIGHT', label: 'Bas droite' },
  ];

  protected readonly edges: { key: 'top' | 'right' | 'bottom' | 'left'; label: string }[] = [
    { key: 'top', label: 'Haut' },
    { key: 'right', label: 'Droite' },
    { key: 'bottom', label: 'Bas' },
    { key: 'left', label: 'Gauche' },
  ];

  protected readonly total = computed(() => {
    const l = this.store.config()?.layout;
    return l ? l.top + l.right + l.bottom + l.left : 0;
  });

  protected readonly lampLeds = computed(() => this.store.status()?.device?.lamps ?? null);

  /** Couleurs du test de disposition (affichées même si la lampe n'est pas branchée) */
  protected readonly testColors = computed(() =>
    this.store.layout().map((p, i) => {
      if (i === 0) {
        return '#FFFFFF';
      }
      return { TOP: '#FF0000', RIGHT: '#00FF00', BOTTOM: '#0000FF', LEFT: '#FFC800' }[p.edge];
    }),
  );

  protected set<K extends keyof LayoutConfig>(key: K, value: LayoutConfig[K]): void {
    this.store.update((c) => ({ ...c, layout: { ...c.layout, [key]: value } }));
  }

  protected setCount(key: 'top' | 'right' | 'bottom' | 'left', event: Event): void {
    const value = Math.max(0, Math.min(200, Math.round(Number((event.target as HTMLInputElement).value))));
    if (!Number.isNaN(value)) {
      this.set(key, value);
    }
  }

  protected setOffset(event: Event): void {
    const value = Math.round(Number((event.target as HTMLInputElement).value));
    if (!Number.isNaN(value)) {
      this.set('offset', value);
    }
  }

  protected setDirection(direction: Direction): void {
    this.set('direction', direction);
  }
}
