import { ChangeDetectionStrategy, Component, ElementRef, computed, input, output, signal, viewChild } from '@angular/core';

import { colorsAt, formatClock, minuteOf, parseMoment } from '../../core/daylight';
import { KeyframeDto, SunTimes } from '../../core/models';

/** Déplacement d'un point clé sur la frise : nouvelle minute de la journée. */
export interface KeyframeMove {
  index: number;
  minute: number;
}

const WIDTH = 960;
const LEFT = 30;
const RIGHT = 20;
const TRACK = WIDTH - LEFT - RIGHT;
const SAMPLES = 96; // un échantillon toutes les 15 minutes
const SNAP_MINUTES = 5;
/** En dessous de cet écart (minutes), deux heures affichées se chevaucheraient */
const LABEL_MIN_GAP = 55;

/**
 * Frise de 24 h : ciel (haut) et horizon (bas) en dégradé, repères du soleil,
 * points clés déplaçables à la souris.
 */
@Component({
  selector: 'app-day-timeline',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg #svg [attr.viewBox]="'0 0 ' + width + ' 214'" (pointermove)="onMove($event)" (pointerup)="endDrag()"
         (pointerleave)="endDrag()">
      <defs>
        <linearGradient id="skyGradient" x1="0" x2="1" y1="0" y2="0">
          @for (s of stops(); track $index) {
            <stop [attr.offset]="s.offset" [attr.stop-color]="s.sky" />
          }
        </linearGradient>
        <linearGradient id="horizonGradient" x1="0" x2="1" y1="0" y2="0">
          @for (s of stops(); track $index) {
            <stop [attr.offset]="s.offset" [attr.stop-color]="s.horizon" />
          }
        </linearGradient>
      </defs>

      <text [attr.x]="left - 6" y="48" class="band-label" text-anchor="end">ciel</text>
      <text [attr.x]="left - 6" y="98" class="band-label" text-anchor="end">bas</text>
      <rect [attr.x]="left" y="20" [attr.width]="track" height="46" rx="6" fill="url(#skyGradient)" />
      <rect [attr.x]="left" y="70" [attr.width]="track" height="46" rx="6" fill="url(#horizonGradient)" />

      @for (h of hours; track h) {
        <line [attr.x1]="x(h * 60)" [attr.x2]="x(h * 60)" y1="118" y2="126" class="tick" />
        <text [attr.x]="x(h * 60)" y="140" class="hour" text-anchor="middle">{{ h }}h</text>
      }

      @for (m of sunMarkers(); track m.label) {
        <line [attr.x1]="x(m.minute)" [attr.x2]="x(m.minute)" y1="12" y2="118" class="sun-line" />
        <text [attr.x]="x(m.minute)" y="10" class="sun-label" text-anchor="middle">{{ m.label }} {{ m.time }}</text>
      }

      @if (now() !== null) {
        <line [attr.x1]="x(now()!)" [attr.x2]="x(now()!)" y1="16" y2="120" class="now" />
      }

      <line [attr.x1]="left" [attr.x2]="left + track" y1="170" y2="170" class="rail" />
      @for (k of handles(); track k.index) {
        <g class="handle" [class.selected]="k.index === selected()" (pointerdown)="startDrag($event, k.index)">
          <line [attr.x1]="x(k.minute)" [attr.x2]="x(k.minute)" y1="118" y2="160" class="stem" />
          <circle [attr.cx]="x(k.minute)" cy="170" r="10" [attr.fill]="k.horizon" />
          <path [attr.d]="topHalf(x(k.minute))" [attr.fill]="k.sky" />
          <circle [attr.cx]="x(k.minute)" cy="170" r="10" class="ring" />
          <text [attr.x]="x(k.minute)" [attr.y]="k.lowLabel ? 208 : 194" text-anchor="middle"
                class="handle-label">{{ k.time }}</text>
        </g>
      }
    </svg>
  `,
  styles: `
    :host { display: block; user-select: none; }
    svg { width: 100%; height: auto; display: block; touch-action: none; }
    .band-label, .hour { fill: var(--text-muted); font-size: 11px; }
    .tick, .rail { stroke: var(--border); stroke-width: 2; }
    .sun-line { stroke: #ffd166; stroke-dasharray: 3 4; stroke-width: 1.2; opacity: 0.8; }
    .sun-label { fill: #ffd166; font-size: 11px; }
    .now { stroke: #fff; stroke-width: 2; }
    .handle { cursor: ew-resize; }
    .stem { stroke: var(--text-muted); stroke-width: 1; opacity: 0.6; }
    .ring { fill: none; stroke: #fff; stroke-width: 1.5; }
    .handle.selected .ring { stroke: var(--accent); stroke-width: 3; }
    .handle-label { fill: var(--text-muted); font-size: 10px; }
    .handle.selected .handle-label { fill: var(--text); font-weight: 600; }
  `,
})
export class DayTimelineComponent {
  readonly keyframes = input.required<KeyframeDto[]>();
  readonly sun = input.required<SunTimes>();
  /** Minute actuelle (trait blanc), ou null si la date affichée n'est pas aujourd'hui */
  readonly now = input<number | null>(null);
  readonly selected = input<number | null>(null);
  readonly select = output<number>();
  readonly move = output<KeyframeMove>();

  private readonly svg = viewChild.required<ElementRef<SVGSVGElement>>('svg');
  private readonly dragging = signal<number | null>(null);

  protected readonly width = WIDTH;
  protected readonly left = LEFT;
  protected readonly track = TRACK;
  protected readonly hours = [0, 3, 6, 9, 12, 15, 18, 21, 24];

  protected readonly stops = computed(() => {
    const keyframes = this.keyframes();
    const sun = this.sun();
    return Array.from({ length: SAMPLES + 1 }, (_, i) => {
      const minute = (i * 1440) / SAMPLES;
      const c = colorsAt(minute % 1440, keyframes, sun);
      return { offset: i / SAMPLES, sky: c.sky, horizon: c.horizon };
    });
  });

  /** Poignées des points clés ; l'heure d'un point trop proche du précédent est décalée d'une ligne. */
  protected readonly handles = computed(() => {
    const handles = this.keyframes()
      .map((k, index) => {
        const minute = minuteOf(parseMoment(k.moment), this.sun());
        return { index, minute, time: formatClock(minute), horizon: k.horizon, sky: k.sky || k.horizon, lowLabel: false };
      })
      .sort((a, b) => a.minute - b.minute);
    handles.forEach((h, i) => {
      const previous = handles[i - 1];
      h.lowLabel = !!previous && !previous.lowLabel && h.minute - previous.minute < LABEL_MIN_GAP;
    });
    return handles;
  });

  protected readonly sunMarkers = computed(() => {
    const sun = this.sun();
    const markers: { label: string; minute: number; time: string }[] = [];
    if (sun.sunrise !== null) {
      markers.push({ label: 'lever', minute: sun.sunrise, time: formatClock(sun.sunrise) });
    }
    markers.push({ label: 'midi', minute: sun.noon, time: formatClock(sun.noon) });
    if (sun.sunset !== null) {
      markers.push({ label: 'coucher', minute: sun.sunset, time: formatClock(sun.sunset) });
    }
    return markers;
  });

  protected x(minute: number): number {
    return LEFT + (minute / 1440) * TRACK;
  }

  /** Demi-disque supérieur (couleur du ciel) d'une poignée */
  protected topHalf(cx: number): string {
    return `M ${cx - 10} 170 A 10 10 0 0 1 ${cx + 10} 170 Z`;
  }

  protected startDrag(event: PointerEvent, index: number): void {
    event.preventDefault();
    this.dragging.set(index);
    this.select.emit(index);
  }

  protected onMove(event: PointerEvent): void {
    const index = this.dragging();
    if (index === null) {
      return;
    }
    const svg = this.svg().nativeElement;
    const box = svg.getBoundingClientRect();
    const viewX = ((event.clientX - box.left) / box.width) * WIDTH;
    const raw = ((viewX - LEFT) / TRACK) * 1440;
    const minute = Math.round(Math.max(0, Math.min(1439, raw)) / SNAP_MINUTES) * SNAP_MINUTES;
    this.move.emit({ index, minute });
  }

  protected endDrag(): void {
    this.dragging.set(null);
  }
}
