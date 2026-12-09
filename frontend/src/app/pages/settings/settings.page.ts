import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';

import { ApiService } from '../../core/api.service';
import { LightStore, errorMessage } from '../../core/light.store';
import { AutostartState, StartupMode } from '../../core/models';
import { ToastService } from '../../core/toast.service';

/** Démarrage, fichier de configuration brut, journal et arrêt de l'application. */
@Component({
  selector: 'app-settings-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './settings.page.html',
  styleUrl: './settings.page.scss',
})
export class SettingsPage {
  protected readonly store = inject(LightStore);
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);

  protected readonly startupModes: { value: StartupMode; label: string }[] = [
    { value: 'SYNC', label: 'Synchro écran' },
    { value: 'DAYLIGHT', label: 'Lumière du jour' },
    { value: 'STATIC', label: 'Couleur fixe' },
    { value: 'OFF', label: 'Éteint' },
  ];

  protected readonly raw = signal('');
  protected readonly rawDirty = signal(false);
  protected readonly rawError = signal<string | null>(null);
  protected readonly logs = signal<string[]>([]);
  protected readonly logFile = signal('');
  protected readonly autoRefresh = signal(false);
  protected readonly quitting = signal(false);
  protected readonly autostart = signal<AutostartState | null>(null);
  protected readonly autostartBusy = signal(false);

  constructor() {
    this.loadAutostart();
    this.loadRaw();
    this.loadLogs();
    const timer = setInterval(() => this.autoRefresh() && this.loadLogs(), 3000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  protected setStartupMode(event: Event): void {
    const mode = (event.target as HTMLSelectElement).value as StartupMode;
    this.store.update((c) => ({ ...c, startupMode: mode }));
    this.toasts.success('Mode de démarrage enregistré');
    setTimeout(() => this.loadRaw(), 800);
  }

  protected loadAutostart(): void {
    this.api.autostart().subscribe({
      next: (state) => this.autostart.set(state),
      error: (error) => this.toasts.error(errorMessage(error)),
    });
  }

  protected toggleAutostart(event: Event): void {
    const checkbox = event.target as HTMLInputElement;
    const enabled = checkbox.checked;
    this.autostartBusy.set(true);
    this.api.setAutostart(enabled).subscribe({
      next: (state) => {
        this.autostart.set(state);
        this.autostartBusy.set(false);
        this.toasts.success(state.enabled ? 'DX Light Java démarrera avec Windows' : 'Démarrage avec Windows désactivé');
      },
      error: (error) => {
        checkbox.checked = !enabled;
        this.autostartBusy.set(false);
        this.toasts.error(errorMessage(error));
      },
    });
  }

  protected loadRaw(): void {
    this.api.rawConfig().subscribe({
      next: (text) => {
        this.raw.set(text);
        this.rawDirty.set(false);
        this.rawError.set(null);
      },
      error: (error) => this.toasts.error(errorMessage(error)),
    });
  }

  protected onRawInput(event: Event): void {
    this.raw.set((event.target as HTMLTextAreaElement).value);
    this.rawDirty.set(true);
  }

  protected saveRaw(): void {
    this.api.saveRawConfig(this.raw()).subscribe({
      next: (config) => {
        this.store.config.set(config);
        this.store.refreshLayout();
        this.rawDirty.set(false);
        this.rawError.set(null);
        this.toasts.success('Fichier enregistré et appliqué');
      },
      error: (error) => this.rawError.set(errorMessage(error)),
    });
  }

  protected reload(): void {
    this.store.reload();
    setTimeout(() => this.loadRaw(), 500);
  }

  protected loadLogs(): void {
    this.api.logs(300).subscribe({
      next: (r) => {
        this.logs.set(r.lines);
        this.logFile.set(r.file);
      },
      error: () => undefined,
    });
  }

  protected toggleAutoRefresh(event: Event): void {
    this.autoRefresh.set((event.target as HTMLInputElement).checked);
  }

  protected logClass(line: string): string {
    return line.includes('[SEVERE]') || line.includes('[WARNING]') ? 'warn' : '';
  }

  protected quit(): void {
    if (!confirm("Quitter DX Light Java ? La bande sera éteinte et l'icône disparaîtra.")) {
      return;
    }
    this.quitting.set(true);
    this.api.quit().subscribe({ error: () => undefined });
  }
}
