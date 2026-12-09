package fr.levente.dxlight.system;

import fr.levente.dxlight.DxLightApp;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Comment relancer l'application en cours, sans ouvrir l'interface (option {@code --no-ui}).
 * <ul>
 *   <li>lancée avec {@code java}/{@code javaw -jar dx-light.jar} → {@code javaw.exe -jar "…\dx-light.jar" --no-ui}
 *       ({@code javaw} pour n'ouvrir aucune console) ;</li>
 *   <li>lancée depuis l'exe produit par jpackage → {@code "DX Light Java.exe" --no-ui} ;</li>
 *   <li>lancée depuis l'IDE (classes hors jar) → rien : l'option n'est pas proposée.</li>
 * </ul>
 *
 * @param target           programme lancé
 * @param arguments        arguments
 * @param workingDirectory dossier de l'application (celui du jar ou de l'exe)
 */
record LaunchCommand(String target, String arguments, String workingDirectory) {

    static final String NO_UI = "--no-ui";

    /** Ligne de commande complète, pour l'affichage. */
    String commandLine() {
        return quote(target) + " " + arguments;
    }

    static Optional<LaunchCommand> detect() {
        return build(ProcessHandle.current().info().command().orElse(null), runningJar().orElse(null));
    }

    /**
     * @param executable chemin de l'exécutable du processus (java, javaw ou lanceur jpackage)
     * @param jar        chemin du jar contenant l'application, s'il y en a un
     */
    static Optional<LaunchCommand> build(String executable, String jar) {
        if (executable == null || executable.isBlank()) {
            return Optional.empty();
        }
        String name = fileName(executable).toLowerCase(Locale.ROOT);
        boolean isJava = name.equals("java.exe") || name.equals("javaw.exe") || name.equals("java") || name.equals("javaw");
        if (!isJava) {
            return Optional.of(new LaunchCommand(executable, NO_UI, parentOf(executable)));
        }
        if (jar == null || !jar.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            return Optional.empty();
        }
        String javaw = parentOf(executable) + (name.endsWith(".exe") ? "\\javaw.exe" : "/javaw");
        return Optional.of(new LaunchCommand(javaw, "-jar " + quote(jar) + " " + NO_UI, parentOf(jar)));
    }

    private static Optional<String> runningJar() {
        try {
            var source = DxLightApp.class.getProtectionDomain().getCodeSource();
            return source == null ? Optional.empty() : Optional.of(Path.of(source.getLocation().toURI()).toString());
        } catch (URISyntaxException | SecurityException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    // Manipulation de chaînes plutôt que Path : les chemins Windows restent testables sur n'importe quel système.
    private static String fileName(String path) {
        return path.substring(lastSeparator(path) + 1);
    }

    /** Dossier parent, sans séparateur final. */
    private static String parentOf(String path) {
        return path.substring(0, Math.max(0, lastSeparator(path)));
    }

    private static int lastSeparator(String path) {
        return Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/'));
    }

    private static String quote(String path) {
        return '"' + path + '"';
    }
}
