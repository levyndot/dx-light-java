package fr.levente.dxlight.daylight;

import fr.levente.dxlight.color.ColorProcessor;
import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.protocol.LedSegment;
import fr.levente.dxlight.sync.LedZone;
import fr.levente.dxlight.sync.SegmentEncoder;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Applique la lumière du jour : recalcule les couleurs régulièrement et ne les renvoie à la lampe
 * que si elles ont changé. Propose aussi un aperçu accéléré d'une journée complète.
 */
public final class DaylightEngine implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(DaylightEngine.class.getName());
    /** Les couleurs évoluent lentement : une mise à jour toutes les 10 s suffit à rester fluide. */
    private static final long UPDATE_PERIOD_MS = 10_000;
    private static final long PREVIEW_STEP_MS = 50;

    private final DaylightSchedule schedule;
    private final List<LedZone> zones;
    private final ColorProcessor processor;
    private final int maxSegments;
    private final Consumer<List<LedSegment>> output;
    private final Supplier<LocalDateTime> clock;
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("dxlight-daylight").factory());

    private ScheduledFuture<?> task;
    private List<LedSegment> lastSent;
    private LocalDate lastLoggedDate;

    public DaylightEngine(DaylightSchedule schedule, List<LedZone> zones, ColorProcessor processor, int maxSegments,
                          Consumer<List<LedSegment>> output, Supplier<LocalDateTime> clock) {
        this.schedule = schedule;
        this.zones = zones;
        this.processor = processor;
        this.maxSegments = maxSegments;
        this.output = output;
        this.clock = clock;
    }

    /** Suit l'heure réelle. */
    public synchronized void start() {
        cancel();
        lastSent = null;
        task = scheduler.scheduleAtFixedRate(() -> safely(() -> show(clock.get(), false)),
                0, UPDATE_PERIOD_MS, TimeUnit.MILLISECONDS);
    }

    /**
     * Déroule une journée complète (de minuit à minuit) en {@code duration}, puis reprend l'heure réelle.
     */
    public synchronized void preview(Duration duration) {
        cancel();
        LocalDateTime midnight = clock.get().toLocalDate().atStartOfDay();
        long steps = Math.max(1, duration.toMillis() / PREVIEW_STEP_MS);
        long[] step = {0};
        LOG.log(System.Logger.Level.INFO, "Aperçu de la journée du {0} en {1} s", midnight.toLocalDate(), duration.toSeconds());
        task = scheduler.scheduleAtFixedRate(() -> safely(() -> {
            if (step[0] > steps) {
                LOG.log(System.Logger.Level.INFO, "Fin de l'aperçu, retour à l'heure réelle");
                start();
                return;
            }
            long minutes = step[0] * 1440 / steps;
            show(midnight.plusMinutes(minutes), true);
            step[0]++;
        }), 0, PREVIEW_STEP_MS, TimeUnit.MILLISECONDS);
    }

    /** Calcule l'image à un instant donné (exposé pour les tests). */
    List<LedSegment> frameAt(LocalDateTime time) {
        List<Rgb> colors = schedule.colorsAt(time, zones).stream().map(processor::process).toList();
        return SegmentEncoder.encode(colors, maxSegments);
    }

    private void show(LocalDateTime time, boolean preview) {
        if (!preview && !time.toLocalDate().equals(lastLoggedDate)) {
            lastLoggedDate = time.toLocalDate();
            SunCalculator.SunTimes sun = schedule.sunTimes(lastLoggedDate);
            LOG.log(System.Logger.Level.INFO, "Lumière du jour : lever {0}, midi solaire {1}, coucher {2}",
                    sun.sunrise(), sun.solarNoon(), sun.sunset());
        }
        List<LedSegment> frame = frameAt(time);
        if (!frame.equals(lastSent)) {
            output.accept(frame);
            lastSent = frame;
        }
    }

    private void safely(Runnable action) {
        // Une exception non interceptée annulerait silencieusement la tâche planifiée.
        try {
            action.run();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Mise à jour de la lumière du jour ignorée", e);
        }
    }

    private void cancel() {
        if (task != null) {
            task.cancel(false);
            task = null;
        }
    }

    @Override
    public synchronized void close() {
        cancel();
        scheduler.shutdownNow();
    }
}
