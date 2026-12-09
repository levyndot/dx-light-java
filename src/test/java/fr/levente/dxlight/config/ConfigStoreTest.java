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
                AppConfig.StartupMode.STATIC);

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
}
