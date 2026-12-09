package fr.levente.dxlight;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/**
 * Écrit les journaux dans un fichier : en mode zone de notification (javaw) il n'y a pas de console.
 * Fichier : %APPDATA%\dx-light-java\dx-light.log (1 Mo max, 3 fichiers tournants).
 */
final class LogSetup {

    private static final int MAX_BYTES = 1_000_000;
    private static final int FILE_COUNT = 3;

    private LogSetup() {
    }

    static void toFile(Path logFile) {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "%1$tF %1$tT [%4$s] %3$s - %5$s%6$s%n");
        try {
            Files.createDirectories(logFile.getParent());
            String pattern = logFile.toString().replace("%", "%%").replace(".log", "%g.log");
            FileHandler handler = new FileHandler(pattern, MAX_BYTES, FILE_COUNT, true);
            handler.setEncoding("UTF-8");
            handler.setFormatter(new SimpleFormatter());
            handler.setLevel(Level.ALL);
            Logger root = Logger.getLogger("");
            root.addHandler(handler);
            Logger.getLogger("fr.levente.dxlight").setLevel(Level.FINE);
        } catch (IOException e) {
            System.err.println("Journal fichier indisponible : " + e.getMessage());
        }
    }
}
