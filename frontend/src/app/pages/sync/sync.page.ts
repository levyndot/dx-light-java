import { ChangeDetectionStrategy, Component, inject } from '@angular/core';

import { LightStore } from '../../core/light.store';
import { AppConfig, CaptureMode, ColorConfig, SyncConfig, WireOrder } from '../../core/models';
import { SliderFieldComponent } from '../../shared/slider-field.component';
import { StripPreviewComponent } from '../../shared/strip-preview.component';

/** Réglages de la synchro écran et du traitement des couleurs, appliqués immédiatement. */
@Component({
  selector: 'app-sync-page',
  imports: [SliderFieldComponent, StripPreviewComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './sync.page.html',
  styleUrl: './sync.page.scss',
})
export class SyncPage {
  protected readonly store = inject(LightStore);

  protected readonly captureModes: { value: CaptureMode; label: string }[] = [
    { value: 'AUTO', label: 'Automatique (DXGI, puis GDI, puis Robot)' },
    { value: 'DXGI', label: 'DXGI : carte graphique, la plus rapide' },
    { value: 'GDI', label: 'GDI : Windows, ~70 ms par image en 4K' },
    { value: 'ROBOT', label: 'Robot : Java, lente' },
  ];

  protected readonly wireOrders: WireOrder[] = ['RGB', 'RBG', 'GRB', 'GBR', 'BRG', 'BGR'];

  protected setSync<K extends keyof SyncConfig>(key: K, value: SyncConfig[K]): void {
    this.store.update((c: AppConfig) => ({ ...c, sync: { ...c.sync, [key]: value } }));
  }

  protected setColor<K extends keyof ColorConfig>(key: K, value: ColorConfig[K]): void {
    this.store.update((c: AppConfig) => ({ ...c, color: { ...c.color, [key]: value } }));
  }

  protected selectValue(event: Event): string {
    return (event.target as HTMLSelectElement).value;
  }

  protected checked(event: Event): boolean {
    return (event.target as HTMLInputElement).checked;
  }
}
