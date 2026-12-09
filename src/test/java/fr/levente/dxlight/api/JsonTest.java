package fr.levente.dxlight.api;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonTest {

    @Test
    void writesObjectsArraysAndEscapedText() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("texte", "guillemet \" et\nretour");
        value.put("entier", 42);
        value.put("decimal", 0.5);
        value.put("liste", List.of(true, false));
        value.put("vide", null);

        assertThat(Json.write(value)).isEqualTo(
                "{\"texte\":\"guillemet \\\" et\\nretour\",\"entier\":42,\"decimal\":0.5,\"liste\":[true,false],\"vide\":null}");
    }

    @Test
    void parsesWhatItWrites() {
        String json = "{\"a\":{\"b\":[1,2.5,\"x\"]},\"c\":true,\"d\":null,\"e\":\"é\\u00e9\"}";

        Map<String, Object> parsed = Json.parseObject(json);

        assertThat(parsed.get("c")).isEqualTo(true);
        assertThat(parsed.get("e")).isEqualTo("éé");
        assertThat(parsed).containsKey("d");
        assertThat(Json.write(parsed)).isEqualTo("{\"a\":{\"b\":[1,2.5,\"x\"]},\"c\":true,\"d\":null,\"e\":\"éé\"}");
    }

    @Test
    void reportsMalformedInputWithPosition() {
        assertThatThrownBy(() -> Json.parse("{\"a\":")).hasMessageContaining("position");
        assertThatThrownBy(() -> Json.parse("[1,2] x")).hasMessageContaining("inattendu");
        assertThatThrownBy(() -> Json.parseObject("[1]")).hasMessageContaining("objet JSON");
    }
}
