package io.github.y15173334444.csc_aviation.node;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 用稳定的引脚和参数键核对两套文案。 / Check both locales against the stable pin and parameter keys. */
class AviationNodeLanguageTest {
    @Test
    void bothLanguagesCoverEveryNodeControl() throws IOException {
        var zh = language("zh_cn");
        var en = language("en_us");
        assertEquals(zh.keySet(), en.keySet());
        for (var language : List.of(zh, en)) {
            checkSchema(language, CyclicPitchNodes.schema());
            checkSchema(language, BearingNodes.schema());
        }
    }

    private static void checkSchema(JsonObject lang, CustomNodeType spec) {
        String root = "node." + spec.id().replace(':', '.');
        checkHint(lang, root);
        for (var label : spec.inputLabels()) checkHint(lang, root + ".input." + label);
        for (var label : spec.outputLabels()) checkHint(lang, root + ".output." + label);
        for (var pad : spec.ui().pads())
            checkHint(lang, root + ".pad." + pad.xParamKey() + "." + pad.yParamKey());

        for (var param : spec.params()) {
            String key = root + ".param." + param.key();
            checkHint(lang, key);
            if (param.kind() == ParamKind.BOOL) checkStates(lang, key, 2);
            assertNotEquals(ParamKind.TEXT, param.kind());
        }
        for (var widget : spec.ui().widgets()) {
            String key = root + ".param." + widget.paramKey();
            if (widget.kind() == CustomWidget.Kind.CYCLER) checkStates(lang, key, widget.states());
            if (widget.kind() != CustomWidget.Kind.SLIDER) continue;
            switch (widget.paramKey()) {
                case "s", "a", "angle" -> assertEquals("°", text(lang, key + ".unit"), key);
                case "rpm", "limit" -> assertEquals(" RPM", text(lang, key + ".unit"), key);
                default -> assertFalse(lang.has(key + ".unit"), key);
            }
        }
    }

    private static void checkStates(JsonObject lang, String key, int count) {
        var labels = new HashSet<String>();
        for (int index = 0; index < count; index++)
            assertTrue(labels.add(text(lang, key + ".value." + index)), key);
    }

    private static void checkHint(JsonObject lang, String key) {
        assertNotEquals(text(lang, key), text(lang, key + ".hint"), key);
    }

    private static String text(JsonObject lang, String key) {
        assertTrue(lang.has(key), key);
        String value = lang.get(key).getAsString();
        assertFalse(value.isBlank(), key);
        return value;
    }

    private static JsonObject language(String locale) throws IOException {
        String path = "/assets/csc_aviation/lang/" + locale + ".json";
        var data = AviationNodeLanguageTest.class.getResourceAsStream(path);
        assertNotNull(data, path);
        try (var reader = new InputStreamReader(data, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
