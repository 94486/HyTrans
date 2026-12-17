package com.hytrans.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AsrRoutingTest {
    @Test
    public void parsesConfigAndDefaults() {
        AsrRouting r = AsrRouting.fromText("# comment\nsense=zh-CN,en\nparakeet=fr,de\n");
        assertTrue(r.supportsSense("zh-CN"));
        assertTrue(r.supportsSense("en"));
        assertFalse(r.supportsSense("fr"));
        assertTrue(r.supportsParakeet("fr"));
        assertTrue(r.supportsParakeet("de"));
        assertFalse(r.supportsParakeet("zh-CN"));
        assertEquals("fr", r.normalizeParakeetLang("fr"));
        assertEquals("", r.normalizeParakeetLang("ja"));

        AsrRouting def = AsrRouting.defaults();
        assertTrue(def.supportsSense("ja"));
        assertTrue(def.supportsParakeet("uk"));
        assertFalse(def.supportsParakeet("ar"));
        assertEquals(25, AsrRouting.defaults().parakeetLangs().size());
        assertEquals(6, AsrRouting.defaults().senseLangs().size());
    }

    @Test
    public void resolvesByModeAndAvailability() {
        AsrRouting r = AsrRouting.defaults();
        // auto: SenseVoice for zh/en, Parakeet for fr when available
        assertEquals("sensevoice", r.resolve("auto", "zh-CN", true, true));
        assertEquals("parakeet", r.resolve("auto", "fr", true, true));
        assertEquals("none", r.resolve("auto", "fr", true, false));
        assertEquals("none", r.resolve("auto", "ar", true, true));
        // empty language auto fallback
        assertEquals("sensevoice", r.resolve("auto", "", true, false));
        assertEquals("parakeet", r.resolve("auto", "", false, true));
        assertEquals("none", r.resolve("auto", "", false, false));
        // mode overrides + fallback
        assertEquals("parakeet", r.resolve("parakeet", "fr", true, true));
        assertEquals("sensevoice", r.resolve("parakeet", "zh-CN", true, true));
        assertEquals("none", r.resolve("parakeet", "ar", true, true));
        assertEquals("sensevoice", r.resolve("sensevoice", "en", true, true));
        assertEquals("parakeet", r.resolve("sensevoice", "de", true, true));
        assertEquals("parakeet", r.resolve("sensevoice", "de", false, true));
    }

    @Test
    public void parsesWhitespaceAndDuplicates() {
        AsrRouting r = AsrRouting.fromText("sense = en , en , zh-CN \n parakeet = fr \n");
        assertTrue(r.supportsSense("en"));
        assertTrue(r.supportsSense("zh-CN"));
        assertTrue(r.supportsParakeet("fr"));
        assertEquals(2, r.senseLangs().size());
        assertEquals(1, r.parakeetLangs().size());
    }
}
