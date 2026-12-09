package fr.levente.dxlight.api;

import fr.levente.dxlight.config.AppConfig;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfigJsonTest {

    @Test
    void roundTripThroughJsonTextKeepsEveryValue() {
        AppConfig defaults = AppConfig.defaults();

        String text = Json.write(ConfigJson.toJson(defaults));
        AppConfig back = ConfigJson.fromJson(Json.parseObject(text), AppConfig.defaults());

        assertThat(back).isEqualTo(defaults);
    }

    @Test
    void partialUpdateOnlyChangesTheGivenValues() {
        Map<String, Object> change = Json.parseObject(
                "{\"color\":{\"brightness\":0.4},\"daylight\":{\"keyframes\":[{\"moment\":\"lever-15\",\"horizon\":\"#FF8800\",\"sky\":\"#2040A0\"}]}}");

        AppConfig updated = ConfigJson.fromJson(change, AppConfig.defaults());

        assertThat(updated.brightness()).isEqualTo(0.4);
        assertThat(updated.daylight().keyframes()).isEqualTo("lever-15=#FF8800/#2040A0");
        assertThat(updated.layout()).isEqualTo(AppConfig.defaults().layout());
        assertThat(updated.fps()).isEqualTo(AppConfig.defaults().fps());
    }

    @Test
    void rejectsOutOfRangeValues() {
        assertThatThrownBy(() -> ConfigJson.fromJson(Json.parseObject("{\"sync\":{\"fps\":999}}"), AppConfig.defaults()))
                .hasMessageContaining("sync.fps");
    }
}
