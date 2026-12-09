import { ChangeDetectionStrategy, Component, computed, effect, inject, signal } from '@angular/core';

import { ApiService } from '../../core/api.service';
import { Anchor, describeMoment, formatClock, formatMoment, minuteOf, parseMoment } from '../../core/daylight';
import { LightStore, errorMessage } from '../../core/light.store';
import { DaylightConfig, KeyframeDto, SunTimes } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { DayTimelineComponent, KeyframeMove } from './day-timeline.component';

/** Journée par défaut (identique à DaylightSchedule.DEFAULT_KEYFRAMES côté Java). */
const DEFAULT_KEYFRAMES: KeyframeDto[] = [
  { moment: 'lever-60', horizon: '#0A1030', sky: '#0A1030' },
  { moment: 'lever-20', horizon: '#E0603A', sky: '#2A3C8C' },
  { moment: 'lever+30', horizon: '#FFA060', sky: '#7FA0E0' },
  { moment: 'lever+150', horizon: '#FFFFFF', sky: '#FFFFFF' },
  { moment: 'coucher-150', horizon: '#FFFFFF', sky: '#FFFFFF' },
  { moment: 'coucher-60', horizon: '#FFC080', sky: '#FFC080' },
  { moment: 'coucher-10', horizon: '#FF7A30', sky: '#C05030' },
  { moment: 'coucher+30', horizon: '#802050', sky: '#202A70' },
  { moment: 'coucher+75', horizon: '#0A1030', sky: '#0A1030' },
];

interface Row {
  index: number;
  anchor: Anchor;
  offset: number;
  clock: string;
  time: string;
  description: string;
  horizon: string;
  sky: string;
  gradient: boolean;
}

function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

@Component({
  selector: 'app-daylight-page',
  imports: [DayTimelineComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './daylight.page.html',
  styleUrl: './daylight.page.scss',
})
export class DaylightPage {
  protected readonly store = inject(LightStore);
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);

  /** Copie de travail : rien n'est envoyé à la lampe avant « Enregistrer ». */
  protected readonly draft = signal<DaylightConfig | null>(null);
  protected readonly date = signal(today());
  protected readonly sun = signal<SunTimes | null>(null);
  protected readonly selected = signal<number | null>(null);
  protected readonly saving = signal(false);
  protected readonly time = formatClock;

  protected readonly dirty = computed(() => {
    const saved = this.store.config()?.daylight;
    return !!saved && JSON.stringify(saved) !== JSON.stringify(this.draft());
  });

  protected readonly now = computed(() => {
    if (this.date() !== today()) {
      return null;
    }
    const d = new Date();
    return d.getHours() * 60 + d.getMinutes();
  });

  /** Lignes du tableau, triées dans l'ordre de la journée */
  protected readonly rows = computed<Row[]>(() => {
    const draft = this.draft();
    const sun = this.sun();
    if (!draft || !sun) {
      return [];
    }
    return draft.keyframes
      .map((k, index) => {
        const m = parseMoment(k.moment);
        const minute = minuteOf(m, sun);
        return {
          index,
          minute,
          anchor: m.anchor,
          offset: m.offset,
          clock: formatClock(m.clock),
          time: formatClock(minute),
          description: describeMoment(m),
          horizon: k.horizon,
          sky: k.sky || k.horizon,
          gradient: !!k.sky && k.sky.toUpperCase() !== k.horizon.toUpperCase(),
        };
      })
      .sort((a, b) => a.minute - b.minute);
  });

  constructor() {
    // Initialise la copie de travail dès que la configuration est chargée
    effect(() => {
      const saved = this.store.config()?.daylight;
      if (saved && this.draft() === null) {
        this.draft.set(structuredClone(saved));
      }
    });
    // Horaires du soleil pour les coordonnées et la date affichées (avec un petit délai pendant la saisie)
    effect((onCleanup) => {
      const draft = this.draft();
      const date = this.date();
      if (!draft) {
        return;
      }
      const timer = setTimeout(() => {
        this.api.sun(draft.latitude, draft.longitude, date).subscribe({
          next: (sun) => this.sun.set(sun),
          error: (error) => this.toasts.error(errorMessage(error)),
        });
      }, 250);
      onCleanup(() => clearTimeout(timer));
    });
  }

  // ------------------------------------------------------------------ édition

  protected setCoordinate(field: 'latitude' | 'longitude', event: Event): void {
    const value = Number((event.target as HTMLInputElement).value.replace(',', '.'));
    if (!Number.isNaN(value)) {
      this.patch((d) => ({ ...d, [field]: value }));
    }
  }

  protected useMyLocation(): void {
    if (!navigator.geolocation) {
      this.toasts.error('Géolocalisation indisponible dans ce navigateur');
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        this.patch((d) => ({
          ...d,
          latitude: Math.round(pos.coords.latitude * 100) / 100,
          longitude: Math.round(pos.coords.longitude * 100) / 100,
        }));
        this.toasts.success('Position récupérée');
      },
      () => this.toasts.error('Position refusée ou indisponible'),
    );
  }

  protected setDate(event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    if (value) {
      this.date.set(value);
    }
  }

  protected setAnchor(index: number, event: Event): void {
    const anchor = (event.target as HTMLSelectElement).value as Anchor;
    const sun = this.sun();
    this.updateKeyframe(index, (k) => {
      const current = parseMoment(k.moment);
      // On garde la même heure de la journée en changeant de référence
      const minute = sun ? minuteOf(current, sun) : 720;
      const target = { anchor, offset: 0, clock: Math.round(minute / 5) * 5 };
      if (anchor !== 'heure' && sun) {
        const base = minuteOf({ anchor, offset: 0, clock: 0 }, sun);
        target.offset = Math.round((minute - base) / 5) * 5;
      }
      return { ...k, moment: formatMoment(target) };
    });
  }

  protected setOffset(index: number, event: Event): void {
    const offset = Number((event.target as HTMLInputElement).value);
    if (!Number.isNaN(offset)) {
      this.updateKeyframe(index, (k) => ({ ...k, moment: formatMoment({ ...parseMoment(k.moment), offset }) }));
    }
  }

  protected setClock(index: number, event: Event): void {
    const [h, m] = (event.target as HTMLInputElement).value.split(':').map(Number);
    if (!Number.isNaN(h) && !Number.isNaN(m)) {
      this.updateKeyframe(index, (k) => ({ ...k, moment: formatMoment({ anchor: 'heure', offset: 0, clock: h * 60 + m }) }));
    }
  }

  protected setColor(index: number, field: 'horizon' | 'sky', event: Event): void {
    const color = (event.target as HTMLInputElement).value.toUpperCase();
    this.updateKeyframe(index, (k) => {
      const updated = { ...k, [field]: color };
      if (field === 'horizon' && (k.sky || k.horizon).toUpperCase() === k.horizon.toUpperCase()) {
        updated.sky = color; // ciel identique tant que le dégradé n'est pas activé
      }
      return updated;
    });
  }

  protected toggleGradient(index: number, event: Event): void {
    const enabled = (event.target as HTMLInputElement).checked;
    this.updateKeyframe(index, (k) => ({ ...k, sky: enabled ? '#4060C0' : k.horizon }));
  }

  /** Glisser-déposer sur la frise : même référence (lever, coucher…), nouveau décalage. */
  protected onMove({ index, minute }: KeyframeMove): void {
    const sun = this.sun();
    if (!sun) {
      return;
    }
    this.updateKeyframe(index, (k) => {
      const m = parseMoment(k.moment);
      if (m.anchor === 'heure') {
        return { ...k, moment: formatMoment({ ...m, clock: minute }) };
      }
      const base = minuteOf({ ...m, offset: 0 }, sun);
      let offset = minute - base;
      if (offset > 720) offset -= 1440;
      if (offset < -720) offset += 1440;
      // Le lever ou le coucher ne tombe pas sur une minute ronde : on arrondit le décalage, pas l'heure
      return { ...k, moment: formatMoment({ ...m, offset: Math.round(offset / 5) * 5 }) };
    });
  }

  protected add(): void {
    this.patch((d) => ({ ...d, keyframes: [...d.keyframes, { moment: 'midi', horizon: '#FFFFFF', sky: '#FFFFFF' }] }));
    this.selected.set((this.draft()?.keyframes.length ?? 1) - 1);
  }

  protected remove(index: number): void {
    if ((this.draft()?.keyframes.length ?? 0) <= 1) {
      this.toasts.error('Il faut garder au moins un point clé');
      return;
    }
    this.patch((d) => ({ ...d, keyframes: d.keyframes.filter((_, i) => i !== index) }));
    this.selected.set(null);
  }

  protected restoreDefaults(): void {
    this.patch((d) => ({ ...d, keyframes: structuredClone(DEFAULT_KEYFRAMES) }));
    this.toasts.info('Journée par défaut restaurée (pensez à enregistrer)');
  }

  protected cancel(): void {
    const saved = this.store.config()?.daylight;
    if (saved) {
      this.draft.set(structuredClone(saved));
    }
  }

  // ------------------------------------------------------------------ actions

  protected save(then?: () => void): void {
    const draft = this.draft();
    const config = this.store.config();
    if (!draft || !config) {
      return;
    }
    this.saving.set(true);
    this.api.saveConfig({ ...config, daylight: draft }).subscribe({
      next: (saved) => {
        this.store.config.set(saved);
        this.draft.set(structuredClone(saved.daylight));
        this.saving.set(false);
        this.toasts.success('Lumière du jour enregistrée');
        then?.();
      },
      error: (error) => {
        this.saving.set(false);
        this.toasts.error(errorMessage(error));
      },
    });
  }

  protected preview(): void {
    if (this.dirty()) {
      this.save(() => this.store.previewDaylight());
    } else {
      this.store.previewDaylight();
    }
  }

  protected activate(): void {
    if (this.dirty()) {
      this.save(() => this.store.setMode('DAYLIGHT'));
    } else {
      this.store.setMode('DAYLIGHT');
    }
  }

  private patch(change: (d: DaylightConfig) => DaylightConfig): void {
    const current = this.draft();
    if (current) {
      this.draft.set(change(structuredClone(current)));
    }
  }

  private updateKeyframe(index: number, change: (k: KeyframeDto) => KeyframeDto): void {
    this.patch((d) => ({ ...d, keyframes: d.keyframes.map((k, i) => (i === index ? change(k) : k)) }));
  }
}
