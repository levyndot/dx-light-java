package fr.levente.dxlight.system;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Lancement automatique de DX Light Java à l'ouverture de la session Windows.
 */
public interface Autostart {

    /** Vrai si l'option peut être activée (Windows, et application lancée depuis le jar ou l'exe). */
    boolean isSupported();

    /** Vrai si l'application démarre avec Windows (et que Windows ne l'a pas désactivée de son côté). */
    boolean isEnabled();

    /**
     * Active ou désactive le démarrage avec Windows.
     *
     * @throws IllegalStateException si l'option n'est pas disponible ou si le registre refuse l'écriture
     */
    void setEnabled(boolean enabled);

    /** Commande exécutée par Windows à l'ouverture de session. */
    Optional<String> command();

    /**
     * À appeler au lancement : si le démarrage automatique est en place, le fait pointer vers l'application en
     * cours (jar déplacé, passage du jar à l'exe, mise à jour de Java…).
     *
     * @return vrai si l'entrée a été réécrite ou convertie
     */
    boolean refreshIfMoved();

    /**
     * Implémentation adaptée au système courant (inactive hors Windows ou si le système est inaccessible).
     *
     * @param dataDir dossier des données de l'application (l'icône du raccourci y est déposée)
     */
    static Autostart forCurrentPlatform(Path dataDir) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.startsWith("windows")) {
            return unsupported();
        }
        try {
            Registry registry = new JnaRegistry();
            return new WindowsAutostart(registry, new ComShortcutWriter(), startupFolder(registry),
                    LaunchCommand.detect(), () -> iconFile(dataDir));
        } catch (LinkageError e) {
            System.getLogger(Autostart.class.getName())
                    .log(System.Logger.Level.WARNING, "Registre Windows inaccessible", e);
            return unsupported();
        }
    }

    /** Dossier Démarrage de l'utilisateur (éventuellement redirigé), sinon son emplacement par défaut. */
    private static Path startupFolder(Registry registry) {
        return registry.readString("Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\Shell Folders", "Startup")
                .filter(path -> !path.isBlank())
                .map(Path::of)
                .orElseGet(() -> Path.of(System.getenv("APPDATA"), "Microsoft", "Windows", "Start Menu", "Programs",
                        "Startup"));
    }

    /** Dépose l'icône de l'application à côté de la configuration (le raccourci a besoin d'un vrai fichier). */
    private static Path iconFile(Path dataDir) {
        Path target = dataDir.resolve("dx-light.ico");
        try (InputStream in = Autostart.class.getResourceAsStream("/fr/levente/dxlight/dx-light.ico")) {
            if (in == null) {
                return null; // lancé hors jar : le raccourci prendra l'icône du programme
            }
            byte[] bytes = in.readAllBytes();
            if (!Files.exists(target) || Files.size(target) != bytes.length) {
                Files.createDirectories(dataDir);
                Files.write(target, bytes);
            }
            return target;
        } catch (IOException e) {
            return null;
        }
    }

    /** Implémentation inerte (hors Windows, tests…). */
    static Autostart unsupported() {
        return new Autostart() {
            @Override
            public boolean isSupported() {
                return false;
            }

            @Override
            public boolean isEnabled() {
                return false;
            }

            @Override
            public void setEnabled(boolean enabled) {
                throw new IllegalStateException("Le démarrage avec Windows n'est pas disponible ici");
            }

            @Override
            public Optional<String> command() {
                return Optional.empty();
            }

            @Override
            public boolean refreshIfMoved() {
                return false;
            }
        };
    }
}
