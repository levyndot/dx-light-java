package fr.levente.dxlight.sync;

import fr.levente.dxlight.color.ColorProcessor;
import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.protocol.LedSegment;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Boucle de synchronisation en deux fils d'exécution :
 * <ul>
 *   <li><b>capture</b> : capture → correction couleur → lissage, au rythme demandé ;</li>
 *   <li><b>envoi</b> : envoie à la lampe l'image la plus récente et abandonne les précédentes.</li>
 * </ul>
 * La capture de l'image suivante se fait donc pendant l'envoi de la précédente, et une lampe lente
 * ne crée jamais de file d'attente d'images périmées.
 */
public final class ScreenSyncEngine implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(ScreenSyncEngine.class.getName());
    private static final long REPORT_PERIOD_NS = TimeUnit.SECONDS.toNanos(30);

    private final ScreenSampler sampler;
    private final List<LedZone> zones;
    private final ColorSmoother smoother;
    private final ColorProcessor processor;
    private final Consumer<List<LedSegment>> output;
    private final long periodNanos;

    /** Boîte aux lettres d'une seule place : toujours l'image la plus récente. */
    private final BlockingQueue<List<LedSegment>> latest = new ArrayBlockingQueue<>(1);
    private final Stats stats = new Stats();

    private volatile boolean running;
    private Thread captureThread;
    private Thread sendThread;
    private volatile List<Rgb> lastRaw = List.of();

    public ScreenSyncEngine(ScreenSampler sampler, LedLayout layout, double smoothing,
                            ColorProcessor processor, int fps, Consumer<List<LedSegment>> output) {
        this.sampler = sampler;
        this.zones = layout.zones();
        this.smoother = new ColorSmoother(smoothing);
        this.processor = processor;
        this.output = output;
        this.periodNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(5, 1000L / Math.max(1, fps)));
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        smoother.reset();
        latest.clear();
        captureThread = Thread.ofPlatform().daemon().name("dxlight-capture").start(this::captureLoop);
        sendThread = Thread.ofPlatform().daemon().name("dxlight-send").start(this::sendLoop);
        LOG.log(System.Logger.Level.INFO, "Synchro écran démarrée ({0} LED, période {1} ms)",
                zones.size(), TimeUnit.NANOSECONDS.toMillis(periodNanos));
    }

    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        captureThread.interrupt();
        sendThread.interrupt();
        join(captureThread);
        join(sendThread);
        if (captureThread.isAlive() || sendThread.isAlive()) {
            LOG.log(System.Logger.Level.WARNING, "Un fil de synchro ne s''est pas arrêté dans le délai (capture : {0}, envoi : {1})",
                    captureThread.isAlive(), sendThread.isAlive());
        }
        LOG.log(System.Logger.Level.INFO, "Synchro écran arrêtée");
    }

    public synchronized boolean isRunning() {
        return running;
    }

    /** Calcule une image (exposé pour les tests). */
    List<LedSegment> computeFrame() {
        List<Rgb> raw = sampler.sample(zones);
        lastRaw = raw;
        // Lissage APRÈS correction : on mélange les intensités réellement envoyées aux LED.
        // Lissé avant le gamma, un passage rouge → bleu traversait un violet très assombri (effet "fondu au noir").
        List<Rgb> processed = raw.stream().map(processor::process).toList();
        return SegmentEncoder.encode(smoother.apply(processed));
    }

    // ------------------------------------------------------------------ fils d'exécution

    private void captureLoop() {
        long next = System.nanoTime();
        while (running) {
            long start = System.nanoTime();
            try {
                List<LedSegment> frame = computeFrame();
                stats.captured(System.nanoTime() - start);
                if (!latest.offer(frame)) {
                    // L'envoi n'a pas encore pris l'image précédente : on la remplace.
                    latest.clear();
                    latest.offer(frame);
                    stats.dropped();
                }
            } catch (RuntimeException e) {
                stats.error(e);
            }
            next += periodNanos;
            long wait = next - System.nanoTime();
            if (wait > 0) {
                sleepNanos(wait);
            } else {
                next = System.nanoTime(); // en retard : on ne cherche pas à rattraper
            }
        }
    }

    private void sendLoop() {
        while (running) {
            try {
                List<LedSegment> frame = latest.poll(200, TimeUnit.MILLISECONDS);
                if (frame == null) {
                    continue;
                }
                long start = System.nanoTime();
                output.accept(frame);
                stats.sent(System.nanoTime() - start, frame);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                stats.error(e);
            }
        }
    }

    // ------------------------------------------------------------------ outils

    private static void sleepNanos(long nanos) {
        try {
            TimeUnit.NANOSECONDS.sleep(nanos);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void join(Thread thread) {
        try {
            thread.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String rawPreview() {
        List<Rgb> raw = lastRaw;
        StringBuilder sb = new StringBuilder();
        for (int led : new int[] {1, 9, 18, 32, 47, 55, 64, 78}) {
            if (led <= raw.size()) {
                sb.append(led).append('=').append(raw.get(led - 1).toHex()).append(' ');
            }
        }
        return sb.toString().trim();
    }

    /** Mesures de performance, publiées dans le journal toutes les 30 s. */
    private final class Stats {
        private long captures;
        private long captureTotalNs;
        private long captureMaxNs;
        private long sends;
        private long sendTotalNs;
        private long sendMaxNs;
        private long drops;
        private long errors;
        private long windowStart = System.nanoTime();
        private boolean firstReported;

        synchronized void captured(long ns) {
            captures++;
            captureTotalNs += ns;
            captureMaxNs = Math.max(captureMaxNs, ns);
        }

        synchronized void dropped() {
            drops++;
        }

        synchronized void error(RuntimeException e) {
            errors++;
            if (errors == 1 || errors % 300 == 0) {
                LOG.log(System.Logger.Level.WARNING, "Image de synchro ignorée (" + errors + " erreur(s))", e);
            }
        }

        synchronized void sent(long ns, List<LedSegment> frame) {
            sends++;
            sendTotalNs += ns;
            sendMaxNs = Math.max(sendMaxNs, ns);
            long now = System.nanoTime();
            if (!firstReported || now - windowStart > REPORT_PERIOD_NS) {
                firstReported = true;
                report(now, frame);
            }
        }

        private void report(long now, List<LedSegment> frame) {
            double seconds = Math.max(1e-9, (now - windowStart) / 1e9);
            LOG.log(System.Logger.Level.INFO,
                    "Synchro : capture {0} img/s (moy {1} ms, max {2} ms) | envoi {3} img/s (moy {4} ms, max {5} ms) "
                            + "| {6} images remplacées | {7} segments/image",
                    fmt(captures / seconds), ms(captureTotalNs, captures), ms(captureMaxNs, 1),
                    fmt(sends / seconds), ms(sendTotalNs, sends), ms(sendMaxNs, 1), drops, frame.size());
            LOG.log(System.Logger.Level.INFO, "Capture brute (LED 1, 9, 18, 32, 47, 55, 64, 78) : {0}", rawPreview());
            captures = 0;
            captureTotalNs = 0;
            captureMaxNs = 0;
            sends = 0;
            sendTotalNs = 0;
            sendMaxNs = 0;
            drops = 0;
            windowStart = now;
        }

        private static String ms(long totalNs, long count) {
            return fmt(count == 0 ? 0 : totalNs / 1e6 / count);
        }

        private static String fmt(double v) {
            return String.format("%.1f", v);
        }
    }

    /** Arrête la synchro. La capture d'écran n'est pas fermée : elle appartient à l'appelant. */
    @Override
    public void close() {
        stop();
    }
}
