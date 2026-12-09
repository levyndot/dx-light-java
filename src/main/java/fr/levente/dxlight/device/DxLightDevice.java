package fr.levente.dxlight.device;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.protocol.Command;
import fr.levente.dxlight.protocol.DeviceInfo;
import fr.levente.dxlight.protocol.FrameBuilder;
import fr.levente.dxlight.protocol.LedSegment;
import fr.levente.dxlight.protocol.MessageIdGenerator;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * API haut niveau de la lampe. Thread-safe : l'interface graphique et le moteur de synchro
 * peuvent l'utiliser en parallèle.
 */
public final class DxLightDevice implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(DxLightDevice.class.getName());
    private static final int RESPONSE_TIMEOUT_MS = 600;
    private static final int READ_POLL_MS = 100;
    private static final int MAX_RB_SEGMENTS = 49;

    private final HidTransport transport;
    private final FrameBuilder frames = new FrameBuilder(new MessageIdGenerator());
    private final ReentrantLock writeLock = new ReentrantLock();
    private final BlockingQueue<byte[]> responses = new LinkedBlockingQueue<>();
    private final Thread reader;

    private volatile boolean running = true;
    private volatile boolean writeFailed;
    private volatile Consumer<Boolean> syncStatusListener = status -> { };
    private DeviceInfo info;

    public DxLightDevice(HidTransport transport) {
        this.transport = transport;
        this.reader = Thread.ofPlatform().daemon().name("dxlight-hid-reader").start(this::readLoop);
    }

    public static DxLightDevice connect() {
        return new DxLightDevice(Hid4JavaTransport.openFirst());
    }

    // ------------------------------------------------------------------ lecture d'état

    public DeviceInfo readInfo() {
        byte[] response = request(frames.command(Command.READ_DEVICE_INFO))
                .orElseThrow(() -> new IllegalStateException("La lampe ne répond pas à la demande d'informations"));
        info = DeviceInfo.parse(response);
        // Le logiciel d'origine envoie ce paramètre juste après la lecture des infos.
        request(frames.command(Command.SET_OPEN_URL, 0));
        return info;
    }

    public Optional<DeviceInfo> info() {
        return Optional.ofNullable(info);
    }

    /** Appelé quand la lampe signale elle-même un changement de mode synchro. */
    public void onSyncStatusChanged(Consumer<Boolean> listener) {
        this.syncStatusListener = listener;
    }

    // ------------------------------------------------------------------ commandes

    /** Allume tout le ruban d'une couleur unie. */
    public void setColor(Rgb color, int lampsAmount) {
        List<LedSegment> segments = lampsAmount > 0 && lampsAmount < LedSegment.END_OF_STRIP
                ? List.of(new LedSegment(1, color, lampsAmount),
                          new LedSegment(lampsAmount + 1, Rgb.BLACK, LedSegment.END_OF_STRIP))
                : List.of(new LedSegment(1, color, LedSegment.END_OF_STRIP));
        setSegments(segments);
    }

    /** Couleurs fixes par plages (découpées si nécessaire en plusieurs trames). */
    public void setSegments(List<LedSegment> segments) {
        for (int from = 0; from < segments.size(); from += MAX_RB_SEGMENTS) {
            List<LedSegment> chunk = segments.subList(from, Math.min(segments.size(), from + MAX_RB_SEGMENTS));
            send(frames.sectionLed(chunk));
        }
    }

    /** Envoie une image de synchro écran (une couleur par segment). */
    public void sendSyncFrame(List<LedSegment> segments) {
        if (info != null && !info.supportsScFrames()) {
            setSegments(segments);
            return;
        }
        send(frames.syncScreen(segments));
    }

    public void turnOff() {
        request(frames.command(Command.TURN_OFF));
    }

    /** Luminosité matérielle (0..100). */
    public void setBrightness(int percent) {
        request(frames.command(Command.SET_BRIGHTNESS, clamp(percent, 0, 100)));
    }

    /** Effet intégré au firmware. */
    public void setEffect(int effectType, int effectIndex) {
        request(frames.command(Command.SET_LED_EFFECT, effectType, effectIndex));
    }

    public void setEffectSpeed(int percent) {
        request(frames.command(Command.SET_DYNAMIC_SPEED, clamp(percent, 0, 100)));
    }

    public void setSoundSensitivity(int percent) {
        request(frames.command(Command.SET_SOUND_SENSITIVITY, clamp(percent, 0, 100)));
    }

    /** Niveau sonore du PC (0..100) pour les effets "rythme ordinateur" (firmware ≥ 1.8.2). */
    public void sendComputerRhythm(int effectIndex, int level) {
        send(frames.command(Command.SET_COMPUTER_RHYTHM, effectIndex, clamp(level, 0, 100)));
    }

    // ------------------------------------------------------------------ bas niveau

    /** Envoie une trame et attend la réponse portant le même identifiant de message. */
    Optional<byte[]> request(byte[] frame) {
        int id = FrameBuilder.messageId(frame);
        writeLock.lock();
        try {
            responses.clear();
            writeChunks(frame);
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(RESPONSE_TIMEOUT_MS);
            while (System.nanoTime() < deadline) {
                byte[] response = responses.poll(READ_POLL_MS, TimeUnit.MILLISECONDS);
                if (response != null && response.length > 3 && (response[3] & 0xFF) == id) {
                    return Optional.of(response);
                }
            }
            LOG.log(System.Logger.Level.DEBUG, "Pas de réponse pour le message {0}", id);
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } finally {
            writeLock.unlock();
        }
    }

    /** Envoie une trame sans attendre de réponse (flux de synchro). */
    void send(byte[] frame) {
        writeLock.lock();
        try {
            writeChunks(frame);
        } finally {
            writeLock.unlock();
        }
    }

    private void writeChunks(byte[] frame) {
        if (writeFailed) {
            throw new IllegalStateException("Lampe hors service, reconnexion en attente");
        }
        try {
            for (int offset = 0; offset < frame.length; offset += HidTransport.REPORT_SIZE) {
                transport.write(Arrays.copyOfRange(frame, offset, Math.min(frame.length, offset + HidTransport.REPORT_SIZE)));
            }
        } catch (RuntimeException e) {
            // La lampe n'accepte plus de données (firmware saturé) : on la déclare hors service pour que
            // LightController ferme la connexion et la rouvre, au lieu de rester figé.
            writeFailed = true;
            LOG.log(System.Logger.Level.WARNING, "Écriture USB échouée, la lampe va être reconnectée : {0}", e.getMessage());
            throw e;
        }
    }

    private void readLoop() {
        while (running) {
            try {
                transport.read(READ_POLL_MS).ifPresent(this::dispatch);
            } catch (RuntimeException e) {
                if (running) {
                    LOG.log(System.Logger.Level.WARNING, "Lecture HID interrompue : {0}", e.getMessage());
                    running = false;
                }
            }
        }
    }

    private void dispatch(byte[] data) {
        if (data.length < 7 || !isKnownHeader(data)) {
            return;
        }
        if ((data[4] & 0xFF) == Command.SYNC_STATUS_REPORT.code()) {
            syncStatusListener.accept(data[6] != 0);
        }
        responses.offer(data);
    }

    private static boolean isKnownHeader(byte[] data) {
        return (data[0] == 'R' && data[1] == 'B') || (data[0] == 'S' && data[1] == 'C');
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Faux si la lecture USB s'est arrêtée ou si une écriture a échoué : il faut reconnecter. */
    public boolean isAlive() {
        return running && !writeFailed;
    }

    @Override
    public void close() {
        running = false;
        try {
            reader.join(READ_POLL_MS * 3L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        transport.close();
    }
}
