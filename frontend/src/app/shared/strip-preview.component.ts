import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

import { displayColor, isDark } from '../core/color';
import { LedPosition } from '../core/models';

/**
 * Écran dessiné avec le ruban de LED autour, coloré en direct.
 * Les positions viennent de l'API (/api/layout) : elles suivent la disposition configurée.
 */
@Component({
  selector: 'app-strip-preview',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg [attr.viewBox]="'0 0 ' + width + ' ' + height" role="img" aria-label="Aperçu du ruban de LED">
      <defs>
        <filter id="glow" x="-50%" y="-50%" width="200%" height="200%">
          <feGaussianBlur stdDeviation="9" />
        </filter>
      </defs>
      <!-- halo projeté sur le mur -->
      <g filter="url(#glow)" opacity="0.85">
        @for (led of dots(); track $index) {
          @if (!led.dark) {
            <circle [attr.cx]="led.hx" [attr.cy]="led.hy" r="16" [attr.fill]="led.color" />
          }
        }
      </g>
      <!-- l'écran -->
      <rect [attr.x]="margin" [attr.y]="margin" [attr.width]="screenW" [attr.height]="screenH" rx="10"
            class="screen" />
      <rect [attr.x]="margin + screenW / 2 - 40" [attr.y]="margin + screenH" width="80" height="14" class="stand" />
      <!-- les LED -->
      @for (led of dots(); track $index) {
        <circle [attr.cx]="led.x" [attr.cy]="led.y" r="4.2" [attr.fill]="led.color"
                [class.first]="highlightFirst() && $index === 0" />
      }
      @if (highlightFirst() && dots().length) {
        <text [attr.x]="dots()[0].x + labelDx()" [attr.y]="dots()[0].y + labelDy()" class="label">LED 1</text>
      }
    </svg>
  `,
  styles: `
    :host { display: block; }
    svg { width: 100%; height: auto; display: block; }
    .screen { fill: #0b0d13; stroke: #39415c; stroke-width: 2; }
    .stand { fill: #262c40; }
    circle.first { stroke: #fff; stroke-width: 2.5; }
    .label { fill: #fff; font-size: 13px; font-weight: 600; }
  `,
})
export class StripPreviewComponent {
  /** Positions des LED (0..1 sur l'écran) */
  readonly positions = input.required<LedPosition[]>();
  /** Couleurs actuelles (#RRGGBB), une par LED ; noir si absentes */
  readonly colors = input<string[]>([]);
  /** Entoure la LED n° 1 (écran de disposition) */
  readonly highlightFirst = input(false);

  protected readonly width = 640;
  protected readonly height = 400;
  protected readonly margin = 40;
  protected readonly screenW = this.width - 2 * this.margin;
  protected readonly screenH = this.height - 2 * this.margin - 30;

  protected readonly dots = computed(() => {
    const colors = this.colors();
    return this.positions().map((p, i) => {
      const hex = colors[i] ?? '#000000';
      const { x, y } = this.onFrame(p);
      // le halo est décalé vers l'extérieur de l'écran, comme sur le mur
      const out = 16;
      const hx = x + (p.edge === 'LEFT' ? -out : p.edge === 'RIGHT' ? out : 0);
      const hy = y + (p.edge === 'TOP' ? -out : p.edge === 'BOTTOM' ? out : 0);
      return { x, y, hx, hy, color: isDark(hex) ? '#1d2233' : displayColor(hex), dark: isDark(hex) };
    });
  });

  protected readonly labelDx = computed(() => (this.positions()[0]?.edge === 'RIGHT' ? -52 : 10));
  protected readonly labelDy = computed(() => (this.positions()[0]?.edge === 'TOP' ? 20 : -8));

  /** Place la LED sur le cadre de l'écran, côté du bord concerné. */
  private onFrame(p: LedPosition): { x: number; y: number } {
    const left = this.margin;
    const top = this.margin;
    const x = left + p.x * this.screenW;
    const y = top + p.y * this.screenH;
    switch (p.edge) {
      case 'TOP':
        return { x, y: top - 8 };
      case 'BOTTOM':
        return { x, y: top + this.screenH + 8 };
      case 'LEFT':
        return { x: left - 8, y };
      case 'RIGHT':
        return { x: left + this.screenW + 8, y };
    }
  }
}
