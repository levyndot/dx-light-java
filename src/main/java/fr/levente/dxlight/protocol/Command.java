package fr.levente.dxlight.protocol;

/**
 * Codes de commande du contrôleur (octet "action" des trames).
 * <p>
 * Les noms décrivent l'effet observé sur la lampe ; les codes sont ceux attendus par le firmware.
 */
public enum Command {

    /** Trame de synchronisation écran (en-tête "SC", longueur sur 16 bits). */
    SYNC_SCREEN(0x80),
    WRITE_DEVICE_INFO(0x81),
    READ_DEVICE_INFO(0x82),
    READ_DEVICE_UUID(0x83),
    SET_LED_EFFECT(0x85),
    SET_SECTION_LED(0x86),
    SET_BRIGHTNESS(0x87),
    SET_AUTO_OFF(0x89),
    SET_DYNAMIC_SPEED(0x8A),
    SET_SOUND_SENSITIVITY(0x8B),
    SET_EXTERNAL_AUDIO(0x91),
    SET_OPEN_URL(0x93),
    SET_LAMPS_AMOUNT(0x95),
    SET_WHITE_BRIGHT(0x96),
    TURN_OFF(0x97),
    SET_COMPUTER_RHYTHM(0x98),

    /** Notification spontanée envoyée par la lampe (changement d'état de la synchro). */
    SYNC_STATUS_REPORT(0xF1);

    private final int code;

    Command(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }
}
