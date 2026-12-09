/** Contrats de l'API REST de DX Light Java (miroir de ConfigJson / ApiServer côté Java). */

export type Mode = 'SYNC' | 'STATIC' | 'OFF' | 'DAYLIGHT' | 'LAYOUT_TEST';
export type StartupMode = 'SYNC' | 'STATIC' | 'OFF' | 'DAYLIGHT';
export type Corner = 'TOP_LEFT' | 'TOP_RIGHT' | 'BOTTOM_RIGHT' | 'BOTTOM_LEFT';
export type Direction = 'CLOCKWISE' | 'COUNTER_CLOCKWISE';
export type CaptureMode = 'AUTO' | 'DXGI' | 'GDI' | 'ROBOT';
export type WireOrder = 'RGB' | 'RBG' | 'GRB' | 'GBR' | 'BRG' | 'BGR';
export type Edge = 'TOP' | 'RIGHT' | 'BOTTOM' | 'LEFT';

export interface LayoutConfig {
  top: number;
  right: number;
  bottom: number;
  left: number;
  start: Corner;
  direction: Direction;
  offset: number;
  depth: number;
}

export interface SyncConfig {
  display: number;
  capture: CaptureMode;
  fps: number;
  maxSendFps: number;
  maxSegments: number;
  smoothing: number;
}

export interface ColorConfig {
  brightness: number;
  saturation: number;
  blackThreshold: number;
  darkFade: number;
  gamma: number;
  powerLimit: boolean;
  wireOrder: WireOrder;
}

export interface KeyframeDto {
  /** « lever-20 », « midi », « coucher+30 » ou « 22:30 » */
  moment: string;
  horizon: string;
  sky: string;
}

export interface DaylightConfig {
  latitude: number;
  longitude: number;
  keyframes: KeyframeDto[];
}

export interface AppConfig {
  layout: LayoutConfig;
  sync: SyncConfig;
  color: ColorConfig;
  staticColor: string;
  startupMode: StartupMode;
  daylight: DaylightConfig;
}

/** Minutes depuis minuit (décimales) ; null si le soleil ne se lève pas ou ne se couche pas. */
export interface SunTimes {
  date: string;
  sunrise: number | null;
  noon: number;
  sunset: number | null;
  polarDay: boolean;
}

export interface DeviceInfo {
  modelId: string;
  firmware: string;
  lamps: number;
  displaySize: number;
  uuid: string;
}

export interface Status {
  mode: Mode;
  connected: boolean;
  device: DeviceInfo | null;
  sun: SunTimes;
  configFile: string;
  warnings: string[];
}

export interface DisplayInfo {
  index: number;
  label: string;
}

export interface LedPosition {
  x: number;
  y: number;
  edge: Edge;
}

export interface LogsResponse {
  file: string;
  lines: string[];
}

/** Démarrage avec Windows. */
export interface AutostartState {
  /** Faux si l'application tourne depuis l'IDE ou hors Windows. */
  supported: boolean;
  enabled: boolean;
  /** Commande lancée par Windows à l'ouverture de session. */
  command: string | null;
}
