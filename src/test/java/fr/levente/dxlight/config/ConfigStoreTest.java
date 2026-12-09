package fr.levente.dxlight.config;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.color.WireOrder;
import fr.levente.dxlight.sync.CaptureMode;
import fr.levente.dxlight.sync.LedLayout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ConfigStoreTest {

    @Test
    void createsDefaultsOnFirstLoad(@TempDir Path dir) {
        ConfigStore store = new ConfigStore(dir.resolve("sub").resolve("config.properties"));

        AppConfig config = store.load();

        assertThat(config).isEqualTo(AppConfig.defaults());
        assertThat(Files.exists(store.file())).isTrue();
    }

    @Test
    void roundTripsEveryField(@TempDir Path dir) {
        ConfigStore store = new ConfigStore(dir.resolve("config.properties"));
        AppConfig config = new AppConfig(
                new LedLayout(30, 18, 0, 18, LedLayout.Corner.TOP_RIGHT, LedLayout.Direction.COUNTER_CLOCKWISE, 3, 0.2),
                1, CaptureMode.GDI, 45, 40, 25, 0.3, 0.8, 1.5, 15, 20, 2.0, false, WireOrder.GRB, Rgb.fromHex("#FF8800"),
                AppConfig.StartupMode.STATIC,
                new DaylightConfig(43.76, 4.08, "lever=#FF8000/#0000FF ; 22:30=#0A1030"));

        store.save(config);

        assertThat(store.load()).isEqualTo(config);
    }

    @Test
    void acceptsCommaDecimalsTypedByHand(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.properties");
        Files.writeString(file, "color.brightness=0,6\nlayout.start=top_left\n");

        AppConfig config = new ConfigStore(file).load();

        assertThat(config.brightness()).isEqualTo(0.6);
        assertThat(config.layout().start()).isEqualTo(LedLayout.Corner.TOP_LEFT);
    }

    @Test
    void writesAReadableFileWithOneKeyframePerLine(@TempDir Path dir) throws Exception {
        ConfigStore store = new ConfigStore(dir.resolve("config.properties"));

        store.save(AppConfig.defaults());
        String content = Files.readString(store.file());

        assertThat(content).contains("static.color=#0000FF");                 // pas de \# échappé
        assertThat(content).contains("daylight.keyframes=lever-60=#0A1030 ; \\");
        assertThat(content).contains("    coucher+75=#0A1030");
        assertThat(store.load()).isEqualTo(AppConfig.defaults());
    }

    @Test
    void readsKeyframesTypedByHandOnSeveralLines(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.properties");
        Files.writeString(file, """
                daylight.latitude=43,76
                daylight.longitude=4.08
                daylight.keyframes=lever-30=#FF8000/#203080 ; \\
                    midi=#FFFFFF ; \\
                    coucher+45=#0A1030
                """);

        DaylightConfig daylight = new ConfigStore(file).load().daylight();

        assertThat(daylight.latitude()).isEqualTo(43.76);
        assertThat(daylight.keyframes()).isEqualTo("lever-30=#FF8000/#203080 ; midi=#FFFFFF ; coucher+45=#0A1030");
    }
}
