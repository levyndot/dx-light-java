package fr.levente.dxlight.protocol;

import java.util.List;

/**
 * Construit les trames binaires envoyées à la lampe.
 *
 * <pre>
 * Trame "RB" (commandes) :  'R' 'B' | longueur (1 o) | id | commande | données... | checksum
 * Trame "SC" (synchro)   :  'S' 'C' | longueur (2 o, big-endian) | id | 0x80 | segments... | checksum
 * checksum = somme de tous les octets précédents, modulo 256
 * </pre>
 */
public final class FrameBuilder {

    private static final int RB_OVERHEAD = 6;
    private static final int SC_OVERHEAD = 7;
    private static final int RB_MAX_LENGTH = 0xFF;

    private final MessageIdGenerator ids;

    public FrameBuilder(MessageIdGenerator ids) {
        this.ids = ids;
    }

    /** Trame de commande simple avec des paramètres sur un octet chacun. */
    public byte[] command(Command command, int... params) {
        int length = RB_OVERHEAD + params.length;
        byte[] frame = newRbFrame(command, length);
        for (int i = 0; i < params.length; i++) {
            frame[5 + i] = (byte) params[i];
        }
        return seal(frame);
    }

    /** Commande {@link Command#SET_SECTION_LED} : couleurs fixes par plages de LED. */
    public byte[] sectionLed(List<LedSegment> segments) {
        int length = RB_OVERHEAD + segments.size() * LedSegment.ENCODED_SIZE;
        if (length > RB_MAX_LENGTH) {
            throw new IllegalArgumentException("Trop de segments pour une trame RB : " + segments.size());
        }
        byte[] frame = newRbFrame(Command.SET_SECTION_LED, length);
        writeSegments(frame, 5, segments);
        return seal(frame);
    }

    /** Trame de synchronisation écran (pas de limite à 255 octets). */
    public byte[] syncScreen(List<LedSegment> segments) {
        int length = SC_OVERHEAD + segments.size() * LedSegment.ENCODED_SIZE;
        byte[] frame = new byte[length];
        frame[0] = 'S';
        frame[1] = 'C';
        frame[2] = (byte) (length >> 8);
        frame[3] = (byte) length;
        frame[4] = (byte) ids.next();
        frame[5] = (byte) Command.SYNC_SCREEN.code();
        writeSegments(frame, 6, segments);
        return seal(frame);
    }

    /** Identifiant de message d'une trame RB (utilisé pour retrouver la réponse). */
    public static int messageId(byte[] frame) {
        return frame[3] & 0xFF;
    }

    static int checksum(byte[] data, int length) {
        int sum = 0;
        for (int i = 0; i < length; i++) {
            sum += data[i] & 0xFF;
        }
        return sum & 0xFF;
    }

    private byte[] newRbFrame(Command command, int length) {
        byte[] frame = new byte[length];
        frame[0] = 'R';
        frame[1] = 'B';
        frame[2] = (byte) length;
        frame[3] = (byte) ids.next();
        frame[4] = (byte) command.code();
        return frame;
    }

    private static void writeSegments(byte[] frame, int offset, List<LedSegment> segments) {
        for (int i = 0; i < segments.size(); i++) {
            segments.get(i).writeTo(frame, offset + i * LedSegment.ENCODED_SIZE);
        }
    }

    private static byte[] seal(byte[] frame) {
        frame[frame.length - 1] = (byte) checksum(frame, frame.length - 1);
        return frame;
    }
}
