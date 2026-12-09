import { HttpErrorResponse } from '@angular/common/http';
import { DestroyRef, Injectable, computed, inject, signal } from '@angular/core';
import { Subject, debounceTime, switchMap, catchError, EMPTY, tap } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { ApiService } from './api.service';
import { AppConfig, DisplayInfo, LedPosition, Mode, Status } from './models';
import { ToastService } from './toast.service';

const STATUS_POLL_MS = 3000;
const SAVE_DEBOUNCE_MS = 350;

/** Message lisible à partir d'une erreur HTTP de l'API. */
export function errorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return "L'application DX Light Java ne répond pas. Est-elle lancée ?";
    }
    const body = typeof error.error === 'string' ? safeParse(error.error) : error.error;
    return body?.error ?? `Erreur ${error.status}`;
  }
  return String(error);
}

function safeParse(text: string): { error?: string } | null {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

/**
 * État partagé par tous les écrans : statut de la lampe, configuration, couleurs des LED en direct.
 * Les modifications de configuration sont appliquées immédiatement à l'écran puis enregistrées
 * (avec un léger délai pour ne pas envoyer une requête à chaque cran de curseur).
 */
@Injectable({ providedIn: 'root' })
export class LightStore {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  private readonly saves = new Subject<AppConfig>();
  private events?: EventSource;

  readonly status = signal<Status | null>(null);
  readonly config = signal<AppConfig | null>(null);
  readonly leds = signal<string[]>([]);
  readonly layout = signal<LedPosition[]>([]);
  readonly displays = signal<DisplayInfo[]>([]);
  readonly saving = signal(false);
  readonly lastSaved = signal<Date | null>(null);
  readonly reachable = signal(true);

  readonly mode = computed<Mode | null>(() => this.status()?.mode ?? null);
  readonly connected = computed(() => this.status()?.connected ?? false);

  constructor() {
    const destroyRef = inject(DestroyRef);
    this.saves
      .pipe(
        debounceTime(SAVE_DEBOUNCE_MS),
        tap(() => this.saving.set(true)),
        switchMap((config) =>
          this.api.saveConfig(config).pipe(
            catchError((error) => {
              this.saving.set(false);
              this.toasts.error(errorMessage(error));
              this.refreshConfig(); // on revient à l'état réel du serveur
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(destroyRef),
      )
      .subscribe((saved) => {
        this.config.set(saved);
        this.saving.set(false);
        this.lastSaved.set(new Date());
        this.refreshLayout();
      });

    this.refreshStatus();
    this.refreshConfig();
    this.refreshLayout();
    this.api.displays().subscribe({ next: (d) => this.displays.set(d), error: () => this.displays.set([]) });
    const timer = setInterval(() => this.refreshStatus(), STATUS_POLL_MS);
    this.openLedStream();
    destroyRef.onDestroy(() => {
      clearInterval(timer);
      this.events?.close();
    });
  }

  /** Modifie la configuration localement (effet visuel immédiat) puis l'enregistre. */
  update(change: (config: AppConfig) => AppConfig): void {
    const current = this.config();
    if (!current) {
      return;
    }
    const next = change(structuredClone(current));
    this.config.set(next);
    this.saves.next(next);
  }

  setMode(mode: Mode): void {
    this.api.setMode(mode).subscribe({
      next: (status) => this.status.set(status),
      error: (error) => this.toasts.error(errorMessage(error)),
    });
  }

  previewDaylight(): void {
    this.api.previewDaylight().subscribe({
      next: (status) => {
        this.status.set(status);
        this.toasts.info('Aperçu : minuit → minuit en 24 secondes');
      },
      error: (error) => this.toasts.error(errorMessage(error)),
    });
  }

  reload(): void {
    this.api.reloadConfig().subscribe({
      next: ({ warnings, ...config }) => {
        this.config.set(config);
        this.refreshLayout();
        if (warnings.length) {
          warnings.forEach((w) => this.toasts.error(w));
        } else {
          this.toasts.success('Configuration rechargée');
        }
      },
      error: (error) => this.toasts.error(errorMessage(error)),
    });
  }

  refreshConfig(): void {
    this.api.config().subscribe({ next: (c) => this.config.set(c), error: () => undefined });
  }

  refreshLayout(): void {
    this.api.layout().subscribe({ next: (l) => this.layout.set(l), error: () => undefined });
  }

  private refreshStatus(): void {
    this.api.status().subscribe({
      next: (s) => {
        this.status.set(s);
        this.reachable.set(true);
      },
      error: () => this.reachable.set(false),
    });
  }

  /** Couleurs des LED en direct (Server-Sent Events) ; le navigateur se reconnecte tout seul. */
  private openLedStream(): void {
    this.events = new EventSource('/api/leds/stream');
    this.events.onmessage = (event) => this.leds.set(JSON.parse(event.data) as string[]);
  }
}
