/** Petits outils de couleur, sans dépendance. */

export interface Rgb {
  r: number;
  g: number;
  b: number;
}

export function hexToRgb(hex: string): Rgb {
  const value = hex.replace('#', '');
  const n = Number.parseInt(value.length === 6 ? value : '000000', 16);
  return { r: (n >> 16) & 0xff, g: (n >> 8) & 0xff, b: n & 0xff };
}

export function rgbToHex({ r, g, b }: Rgb): string {
  const part = (v: number) => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, '0');
  return `#${part(r)}${part(g)}${part(b)}`.toUpperCase();
}

export function lerpHex(a: string, b: string, t: number): string {
  const ca = hexToRgb(a);
  const cb = hexToRgb(b);
  const u = Math.max(0, Math.min(1, t));
  return rgbToHex({ r: ca.r + (cb.r - ca.r) * u, g: ca.g + (cb.g - ca.g) * u, b: ca.b + (cb.b - ca.b) * u });
}

/**
 * Couleur d'affichage d'une LED à l'écran. Les valeurs envoyées à la lampe sont plafonnées
 * (R+G+B ≤ 255) : un blanc y vaut #555555 alors qu'il éclaire bien blanc. On remonte donc la
 * couleur (au plus ×3) pour que l'aperçu ressemble à ce que l'on voit réellement.
 */
export function displayColor(hex: string): string {
  const c = hexToRgb(hex);
  const max = Math.max(c.r, c.g, c.b);
  if (max === 0) {
    return '#000000';
  }
  const k = Math.min(3, 255 / max);
  return rgbToHex({ r: c.r * k, g: c.g * k, b: c.b * k });
}

/** Une couleur est-elle « éteinte » à l'œil (pour atténuer le halo de l'aperçu) ? */
export function isDark(hex: string): boolean {
  const c = hexToRgb(hex);
  return Math.max(c.r, c.g, c.b) < 8;
}
