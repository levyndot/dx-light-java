import { lerpHex } from './color';
import { KeyframeDto, SunTimes } from './models';

/**
 * Calcul de la journée côté interface : même logique que DaylightSchedule (Java),
 * pour que la frise réagisse instantanément pendant l'édition.
 */

export type Anchor = 'lever' | 'midi' | 'coucher' | 'heure';

export interface Moment {
  anchor: Anchor;
  /** Décalage en minutes (ancres solaires) */
  offset: number;
  /** Minutes depuis minuit (ancre « heure ») */
  clock: number;
}

const DAY = 1440;
const FALLBACK_SUNRISE = 7 * 60;
const FALLBACK_SUNSET = 19 * 60;

export function parseMoment(text: string): Moment {
  const solar = /^(lever|midi|coucher)\s*(?:([+-])\s*(\d+))?$/.exec(text.trim().toLowerCase());
  if (solar) {
    const offset = solar[3] ? Number(solar[3]) * (solar[2] === '-' ? -1 : 1) : 0;
    return { anchor: solar[1] as Anchor, offset, clock: 0 };
  }
  const clock = /^(\d{1,2}):(\d{2})$/.exec(text.trim());
  if (clock) {
    return { anchor: 'heure', offset: 0, clock: Number(clock[1]) * 60 + Number(clock[2]) };
  }
  return { anchor: 'midi', offset: 0, clock: 0 };
}

export function formatMoment(m: Moment): string {
  if (m.anchor === 'heure') {
    return formatClock(m.clock);
  }
  const offset = Math.round(m.offset);
  return offset === 0 ? m.anchor : `${m.anchor}${offset > 0 ? '+' : ''}${offset}`;
}

export function formatClock(minutes: number): string {
  const m = ((Math.round(minutes) % DAY) + DAY) % DAY;
  return `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;
}

/** Heure (minutes depuis minuit) à laquelle tombe un moment, pour les horaires solaires donnés. */
export function minuteOf(m: Moment, sun: SunTimes): number {
  const sunrise = sun.sunrise ?? FALLBACK_SUNRISE;
  const sunset = sun.sunset ?? FALLBACK_SUNSET;
  const base = m.anchor === 'lever' ? sunrise : m.anchor === 'coucher' ? sunset : m.anchor === 'midi' ? sun.noon : m.clock;
  const minute = base + (m.anchor === 'heure' ? 0 : m.offset);
  return ((minute % DAY) + DAY) % DAY;
}

export interface SkyColors {
  horizon: string;
  sky: string;
}

/** Couleurs (horizon et ciel) à une minute de la journée, en interpolant entre les points clés. */
export function colorsAt(minute: number, keyframes: KeyframeDto[], sun: SunTimes): SkyColors {
  if (keyframes.length === 0) {
    return { horizon: '#000000', sky: '#000000' };
  }
  const points = keyframes
    .map((k) => ({ minute: minuteOf(parseMoment(k.moment), sun), horizon: k.horizon, sky: k.sky || k.horizon }))
    .sort((a, b) => a.minute - b.minute);

  let previous = points[points.length - 1];
  let previousMinute = previous.minute - DAY;
  let next = points[0];
  let nextMinute = next.minute;
  points.forEach((p, i) => {
    if (p.minute <= minute) {
      previous = p;
      previousMinute = p.minute;
      const last = i === points.length - 1;
      next = last ? points[0] : points[i + 1];
      nextMinute = last ? points[0].minute + DAY : next.minute;
    }
  });
  const span = nextMinute - previousMinute;
  const t = span <= 0 ? 0 : (minute - previousMinute) / span;
  return { horizon: lerpHex(previous.horizon, next.horizon, t), sky: lerpHex(previous.sky, next.sky, t) };
}

export function describeMoment(m: Moment): string {
  if (m.anchor === 'heure') {
    return `à ${formatClock(m.clock)}`;
  }
  const label = m.anchor === 'lever' ? 'le lever' : m.anchor === 'coucher' ? 'le coucher' : 'midi solaire';
  if (m.offset === 0) {
    return m.anchor === 'midi' ? 'à midi solaire' : `au ${label.replace('le ', '')}`;
  }
  const abs = Math.abs(m.offset);
  const duration = abs >= 60 ? `${Math.floor(abs / 60)} h${abs % 60 ? String(abs % 60).padStart(2, '0') : ''}` : `${abs} min`;
  return `${duration} ${m.offset < 0 ? 'avant' : 'après'} ${label}`;
}
