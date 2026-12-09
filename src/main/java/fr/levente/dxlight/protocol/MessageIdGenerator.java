package fr.levente.dxlight.protocol;

/**
 * Génère l'identifiant de message (1..254) qui permet d'associer une réponse à sa requête.
 */
public final class MessageIdGenerator {

    private static final int MIN_ID = 1;
    private static final int MAX_ID = 254;

    private int current = MIN_ID;

    public synchronized int next() {
        current = current >= MAX_ID ? MIN_ID : current + 1;
        return current;
    }
}
