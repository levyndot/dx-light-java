package fr.levente.dxlight.system;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static fr.levente.dxlight.system.WindowsAutostart.APPROVED_FOLDER_KEY;
import static fr.levente.dxlight.system.WindowsAutostart.LEGACY_APPROVED_RUN_KEY;
import static fr.levente.dxlight.system.WindowsAutostart.LEGACY_RUN_KEY;
import static fr.levente.dxlight.system.WindowsAutostart.NAME;
import static fr.levente.dxlight.system.WindowsAutostart.SHORTCUT_FILE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WindowsAutostartTest {

    private static final LaunchCommand LAUNCH =
            new LaunchCommand("C:\\Apps\\DX Light Java\\runtime\\bin\\javaw.exe", "-jar \"app\\dx-light.jar\" --no-ui",
                    "C:\\Apps\\DX Light Java");
    private static final byte[] DISABLED = {3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    private static final byte[] ENABLED = {2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    /** Registre en mémoire. */
    private static final class FakeRegistry implements Registry {
        final Map<String, Object> values = new HashMap<>();

        @Override
        public Optional<String> readString(String key, String name) {
            return values.get(key + "|" + name) instanceof String s ? Optional.of(s) : Optional.empty();
        }

        @Override
        public Optional<byte[]> readBinary(String key, String name) {
            return values.get(key + "|" + name) instanceof byte[] b ? Optional.of(b) : Optional.empty();
        }

        void writeString(String key, String name, String value) {
            values.put(key + "|" + name, value);
        }

        @Override
        public void deleteValue(String key, String name) {
            values.remove(key + "|" + name);
        }
    }

    /** Écrit dans le fichier la ligne de commande, pour pouvoir vérifier le contenu du « raccourci ». */
    private static final ShortcutWriter FAKE_WRITER = (shortcut, launch, description, icon) -> {
        try {
            Files.writeString(shortcut, launch.commandLine() + " | " + description + " | " + icon);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    };

    @TempDir
    Path startup;

    private final FakeRegistry registry = new FakeRegistry();

    private WindowsAutostart autostart(Optional<LaunchCommand> launch) {
        return new WindowsAutostart(registry, FAKE_WRITER, startup, launch, () -> Path.of("C:\\icone\\dx-light.ico"));
    }

    private Path shortcut() {
        return startup.resolve(SHORTCUT_FILE);
    }

    @Test
    void activer_creeLeRaccourci_puisDesactiver_leSupprime() throws IOException {
        WindowsAutostart autostart = autostart(Optional.of(LAUNCH));
        assertThat(autostart.isEnabled()).isFalse();

        autostart.setEnabled(true);
        assertThat(autostart.isEnabled()).isTrue();
        assertThat(Files.readString(shortcut()))
                .contains(LAUNCH.commandLine())
                .contains(WindowsAutostart.DESCRIPTION)
                .contains("dx-light.ico");

        autostart.setEnabled(false);
        assertThat(autostart.isEnabled()).isFalse();
        assertThat(shortcut()).doesNotExist();
        assertThat(registry.values).isEmpty();
    }

    @Test
    void desactiveDepuisLeGestionnaireDesTaches_estVuCommeInactif_puisReactivable() {
        WindowsAutostart autostart = autostart(Optional.of(LAUNCH));
        autostart.setEnabled(true);
        registry.values.put(APPROVED_FOLDER_KEY + "|" + SHORTCUT_FILE, DISABLED);
        assertThat(autostart.isEnabled()).isFalse();

        autostart.setEnabled(true);
        assertThat(autostart.isEnabled()).isTrue();
        assertThat(registry.readBinary(APPROVED_FOLDER_KEY, SHORTCUT_FILE)).isEmpty();
    }

    @Test
    void marqueWindowsActive_resteActif() {
        WindowsAutostart autostart = autostart(Optional.of(LAUNCH));
        autostart.setEnabled(true);
        registry.values.put(APPROVED_FOLDER_KEY + "|" + SHORTCUT_FILE, ENABLED);
        assertThat(autostart.isEnabled()).isTrue();
    }

    @Test
    void ancienneEntreeRun_convertieEnRaccourciAuLancement() {
        registry.writeString(LEGACY_RUN_KEY, NAME, "\"C:\\jdk\\bin\\javaw.exe\" -jar x.jar --no-ui");
        WindowsAutostart autostart = autostart(Optional.of(LAUNCH));
        assertThat(autostart.isEnabled()).isTrue();

        assertThat(autostart.refreshIfMoved()).isTrue();
        assertThat(shortcut()).exists();
        assertThat(registry.values).isEmpty();
        assertThat(autostart.isEnabled()).isTrue();
    }

    @Test
    void ancienneEntreeRunDesactiveeParWindows_supprimeeSansCreerDeRaccourci() {
        registry.writeString(LEGACY_RUN_KEY, NAME, "\"C:\\jdk\\bin\\javaw.exe\" -jar x.jar --no-ui");
        registry.values.put(LEGACY_APPROVED_RUN_KEY + "|" + NAME, DISABLED);
        WindowsAutostart autostart = autostart(Optional.of(LAUNCH));

        autostart.refreshIfMoved();
        assertThat(shortcut()).doesNotExist();
        assertThat(registry.values).isEmpty();
    }

    @Test
    void raccourciExistant_reecritVersLEmplacementActuel_sansToucherALaDesactivation() throws IOException {
        Files.writeString(shortcut(), "ancien emplacement");
        registry.values.put(APPROVED_FOLDER_KEY + "|" + SHORTCUT_FILE, DISABLED);
        WindowsAutostart autostart = autostart(Optional.of(LAUNCH));

        assertThat(autostart.refreshIfMoved()).isTrue();
        assertThat(Files.readString(shortcut())).contains(LAUNCH.commandLine());
        assertThat(autostart.isEnabled()).isFalse();
    }

    @Test
    void optionInactive_rienNEstCreeAuLancement() {
        assertThat(autostart(Optional.of(LAUNCH)).refreshIfMoved()).isFalse();
        assertThat(shortcut()).doesNotExist();
    }

    @Test
    void sansCommande_activationRefuseeAvecUnMessageClair() {
        WindowsAutostart fromIde = autostart(Optional.empty());
        assertThat(fromIde.isSupported()).isFalse();
        assertThatThrownBy(() -> fromIde.setEnabled(true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dx-light.bat");
    }
}
