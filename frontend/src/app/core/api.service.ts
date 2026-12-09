import { HttpClient, HttpInterceptorFn } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { AppConfig, AutostartState, DisplayInfo, LedPosition, LogsResponse, Mode, Status, SunTimes } from './models';

/**
 * Ajoute l'en-tête exigé par l'API pour toute requête qui modifie quelque chose
 * (protection contre les requêtes forgées par un autre site).
 */
export const dxLightHeaderInterceptor: HttpInterceptorFn = (req, next) =>
  req.method === 'GET' ? next(req) : next(req.clone({ setHeaders: { 'X-DxLight': '1' } }));

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  status(): Observable<Status> {
    return this.http.get<Status>('/api/status');
  }

  setMode(mode: Mode): Observable<Status> {
    return this.http.post<Status>('/api/mode', { mode });
  }

  config(): Observable<AppConfig> {
    return this.http.get<AppConfig>('/api/config');
  }

  saveConfig(config: AppConfig): Observable<AppConfig> {
    return this.http.put<AppConfig>('/api/config', config);
  }

  reloadConfig(): Observable<AppConfig & { warnings: string[] }> {
    return this.http.post<AppConfig & { warnings: string[] }>('/api/config/reload', {});
  }

  rawConfig(): Observable<string> {
    return this.http.get('/api/config/raw', { responseType: 'text' });
  }

  saveRawConfig(content: string): Observable<AppConfig> {
    return this.http.put<AppConfig>('/api/config/raw', content, { headers: { 'Content-Type': 'text/plain' } });
  }

  displays(): Observable<DisplayInfo[]> {
    return this.http.get<DisplayInfo[]>('/api/displays');
  }

  layout(): Observable<LedPosition[]> {
    return this.http.get<LedPosition[]>('/api/layout');
  }

  sun(latitude: number, longitude: number, date?: string): Observable<SunTimes> {
    const params: Record<string, string> = { lat: String(latitude), lon: String(longitude) };
    if (date) {
      params['date'] = date;
    }
    return this.http.get<SunTimes>('/api/sun', { params });
  }

  previewDaylight(): Observable<Status> {
    return this.http.post<Status>('/api/daylight/preview', {});
  }

  logs(lines = 300): Observable<LogsResponse> {
    return this.http.get<LogsResponse>('/api/logs', { params: { lines } });
  }

  autostart(): Observable<AutostartState> {
    return this.http.get<AutostartState>('/api/autostart');
  }

  setAutostart(enabled: boolean): Observable<AutostartState> {
    return this.http.put<AutostartState>('/api/autostart', { enabled });
  }

  quit(): Observable<unknown> {
    return this.http.post('/api/quit', {});
  }
}
