import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/** Curseur avec libellé, valeur affichée et explication. */
@Component({
  selector: 'app-slider-field',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="head">
      <span class="label">{{ label() }}</span>
      <span class="value">{{ format(value()) }}{{ unit() }}</span>
    </div>
    <input type="range" [min]="min()" [max]="max()" [step]="step()" [value]="value()"
           [attr.aria-label]="label()" (input)="onInput($event)" />
    @if (hint()) {
      <div class="hint">{{ hint() }}</div>
    }
  `,
  styles: `
    :host { display: block; }
    .head { display: flex; justify-content: space-between; align-items: baseline; }
    .label { font-weight: 550; }
    .value { font-variant-numeric: tabular-nums; color: var(--accent); font-weight: 600; }
  `,
})
export class SliderFieldComponent {
  readonly label = input.required<string>();
  readonly value = input.required<number>();
  readonly min = input(0);
  readonly max = input(100);
  readonly step = input(1);
  readonly unit = input('');
  readonly hint = input('');
  /** Nombre de décimales affichées */
  readonly decimals = input(0);
  readonly valueChange = output<number>();

  protected format(v: number): string {
    return v.toFixed(this.decimals());
  }

  protected onInput(event: Event): void {
    this.valueChange.emit(Number((event.target as HTMLInputElement).value));
  }
}
