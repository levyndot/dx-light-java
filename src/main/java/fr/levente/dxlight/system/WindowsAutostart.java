package fr.levente.dxlight.system;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Démarrage avec Windows par un raccourci « DX Light Java » dans le dossier Démarrage de l'utilisateur.
 * <p>
 * Un raccourci plutôt qu'une entrée de la clé {@code Run} : le Gestionnaire des tâches (onglet « Applications de
 * démarrage ») affiche alors le nom et l'icône du raccourci, au lieu de « javaw.exe » avec l'icône de Java.
 * <p>
 * Windows peut désactiver un raccourci sans le supprimer (Gestionnaire des tâches ou Paramètres) : il le note dans
 * {@code …\Explorer\StartupApproved\StartupFolder} (premier octet impair = désactivé). On en tient compte pour
 * afficher l'état réel, et on efface cette marque quand l'utilisateur réactive l'option depuis DX Light Java.
 * <p>
 * Les versions précédentes utilisaient la clé {@code Run} : cette ancienne entrée est convertie en raccourci au
 * lancement suivant.
 */
final class WindowsAutostart implements Autostart {

    static final String NAME = "DX Light Java";
    static final String SHORTCUT_FILE = NAME + ".lnk";
    static final String DESCRIPTION = "Rétroéclairage d'écran DX Light";
    static final String APPROVED_FOLDER_KEY =
            "Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\StartupApproved\\StartupFolder";
    static final String LEGACY_RUN_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    static final String LEGACY_APPROVED_RUN_KEY =
            "Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\StartupApproved\\Run";

    private static final System.Logger LOG = System.getLogger(WindowsAutostart.class.getName());

    private final Registry registry;
    private final ShortcutWriter writer;
    private final Path shortcut;
    private final Optional<LaunchCommand> launch;
    private final Supplier<Path> icon;

    /**
     * @param startupFolder dossier Démarrage de l'utilisateur
     * @param icon          fournit le fichier d'icône du raccourci (peut renvoyer {@code null})
     */
    WindowsAutostart(Registry registry, ShortcutWriter writer, Path startupFolder, Optional<LaunchCommand> launch,
                     Supplier<Path> icon) {
        this.registry = registry;
        this.writer = writer;
        this.shortcut = startupFolder.resolve(SHORTCUT_FILE);
        this.launch = launch;
        this.icon = icon;
    }

    @Override
    public boolean isSupported() {
        return launch.isPresent();
    }

    @Override
    public boolean isEnabled() {
        boolean viaShortcut = Files.exists(shortcut) && !disabledByWindows(APPROVED_FOLDER_KEY, SHORTCUT_FILE);
        boolean viaLegacyRun = registry.readString(LEGACY_RUN_KEY, NAME).isPresent()
                && !disabledByWindows(LEGACY_APPROVED_RUN_KEY, NAME);
        return viaShortcut || viaLegacyRun;
    }

    @Override
    public synchronized void setEnabled(boolean enabled) {
        if (enabled) {
            LaunchCommand command = launch.orElseThrow(() -> new IllegalStateException(
                    "Démarrage avec Windows indisponible : lancez DX Light Java depuis dx-light.bat ou l'exe"));
            writeShortcut(command);
            registry.deleteValue(APPROVED_FOLDER_KEY, SHORTCUT_FILE);
            removeLegacyEntry();
            LOG.log(System.Logger.Level.INFO, "Démarrage avec Windows activé : {0} ({1})", shortcut, command.commandLine());
        } else {
            try {
                Files.deleteIfExists(shortcut);
            } catch (IOException e) {
                throw new IllegalStateException("Impossible de supprimer " + shortcut + " : " + e.getMessage(), e);
            }
            registry.deleteValue(APPROVED_FOLDER_KEY, SHORTCUT_FILE);
            removeLegacyEntry();
            LOG.log(System.Logger.Level.INFO, "Démarrage avec Windows désactivé");
        }
    }

    @Override
    public Optional<String> command() {
        return launch.map(LaunchCommand::commandLine);
    }

    /**
     * Au lancement : réécrit le raccourci s'il existe (il suit ainsi l'application si elle a été déplacée, sans
     * toucher à une éventuelle désactivation par Windows), et convertit l'ancienne entrée {@code Run}.
     */
    @Override
    public synchronized boolean refreshIfMoved() {
        if (launch.isEmpty()) {
            return false;
        }
        Optional<String> legacy = registry.readString(LEGACY_RUN_KEY, NAME);
        if (legacy.isPresent()) {
            boolean wasActive = !disabledByWindows(LEGACY_APPROVED_RUN_KEY, NAME);
            removeLegacyEntry();
            if (wasActive) {
                writeShortcut(launch.get());
            }
            LOG.log(System.Logger.Level.INFO, "Ancienne entrée de démarrage (clé Run) convertie en raccourci : {0}",
                    wasActive ? shortcut : "désactivée, supprimée");
            return true;
        }
        if (Files.exists(shortcut)) {
            writeShortcut(launch.get());
            return true;
        }
        return false;
    }

    private void writeShortcut(LaunchCommand command) {
        try {
            writer.write(shortcut, command, DESCRIPTION, icon.get());
        } catch (UncheckedIOException e) {
            throw new IllegalStateException("Impossible de créer " + shortcut + " : " + e.getCause().getMessage(), e);
        }
    }

    private void removeLegacyEntry() {
        registry.deleteValue(LEGACY_RUN_KEY, NAME);
        registry.deleteValue(LEGACY_APPROVED_RUN_KEY, NAME);
    }

    private boolean disabledByWindows(String key, String name) {
        return registry.readBinary(key, name)
                .filter(flags -> flags.length > 0 && (flags[0] & 1) == 1)
                .isPresent();
    }
}
