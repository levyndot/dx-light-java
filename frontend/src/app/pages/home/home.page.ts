import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';

import { formatClock } from '../../core/daylight';
import { LightStore } from '../../core/light.store';
import { Mode } from '../../core/models';
import { SliderFieldComponent } from '../../shared/slider-field.component';
import { StripPreviewComponent } from '../../shared/strip-preview.component';

interface ModeCard {
  mode: Mode;
  title: string;
  description: string;
  icon: string;
}

@Component({
  selector: 'app-home-page',
  imports: [StripPreviewComponent, SliderFieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './home.page.html',
  styleUrl: './home.page.scss',
})
export class HomePage {
  protected readonly store = inject(LightStore);

  protected readonly modes: ModeCard[] = [
    { mode: 'SYNC', title: 'Synchro écran', description: 'Les LED prolongent l’image', icon: '▣' },
    { mode: 'DAYLIGHT', title: 'Lumière du jour', description: 'Suit la course du soleil', icon: '☀' },
    { mode: 'STATIC', title: 'Couleur fixe', description: 'Une ambiance unie', icon: '●' },
    { mode: 'OFF', title: 'Éteint', description: 'Bande éteinte', icon: '○' },
  ];

  protected readonly presets = ['#FFFFFF', '#FFD7A0', '#FF8C42', '#FF4D6D', '#B05CFF', '#3A86FF', '#2EC4B6', '#80ED99'];

  protected readonly brightness = computed(() => Math.round((this.store.config()?.color.brightness ?? 1) * 100));
  protected readonly staticColor = computed(() => this.store.config()?.staticColor ?? '#FFFFFF');

  protected readonly sunSummary = computed(() => {
    const sun = this.store.status()?.sun;
    if (!sun) {
      return null;
    }
    return {
      sunrise: sun.sunrise === null ? '—' : formatClock(sun.sunrise),
      noon: formatClock(sun.noon),
      sunset: sun.sunset === null ? '—' : formatClock(sun.sunset),
    };
  });

  protected setBrightness(percent: number): void {
    this.store.update((c) => ({ ...c, color: { ...c.color, brightness: percent / 100 } }));
  }

  protected setStaticColor(color: string): void {
    this.store.update((c) => ({ ...c, staticColor: color.toUpperCase() }));
    if (this.store.mode() !== 'STATIC') {
      this.store.setMode('STATIC');
    }
  }

  protected onColorInput(event: Event): void {
    this.setStaticColor((event.target as HTMLInputElement).value);
  }
}
