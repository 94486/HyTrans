package com.hytrans.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LanGatewayTest {
    @Test
    public void infersTargetLanguageFromInstructions() {
        assertEquals("en", LanGateway.inferTargetLanguage("Translate to English"));
        assertEquals("zh-CN", LanGateway.inferTargetLanguage("Translate the following into Simplified Chinese"));
        assertEquals("ja", LanGateway.inferTargetLanguage("请翻译成日语"));
        assertEquals("fr", LanGateway.inferTargetLanguage("请把下面的内容翻译成 fr"));
        assertEquals("de", LanGateway.inferTargetLanguage("target language: German"));
        assertEquals("zh-TW", LanGateway.inferTargetLanguage("Translate to Traditional Chinese"));
        assertEquals("ja", LanGateway.inferTargetLanguage("\"target\": \"ja\""));
    }

    @Test
    public void doesNotFalsePositiveOnOrdinaryText() {
        // 不能把 this/thanks 里的 hi/th 误判成印地语/泰语
        assertEquals("", LanGateway.inferTargetLanguage("You are a helpful assistant. Thanks for your help."));
        assertEquals("", LanGateway.inferTargetLanguage("Hello world"));
    }

    @Test
    public void infersSourceLanguageByScriptAndAvoidsSameAsTarget() {
        assertEquals("zh-CN", LanGateway.inferSourceLanguage("你好，世界", "en"));
        assertEquals("ja", LanGateway.inferSourceLanguage("こんにちは世界", "en"));
        assertEquals("ko", LanGateway.inferSourceLanguage("안녕하세요 세계", "en"));
        assertEquals("ru", LanGateway.inferSourceLanguage("Привет мир", "en"));
        assertEquals("en", LanGateway.inferSourceLanguage("Hello world", "fr"));
        // 英文文本目标也是英文时翻转为中文
        assertEquals("zh-CN", LanGateway.inferSourceLanguage("Hello world", "en"));
    }

    @Test
    public void extractsUserPayloadFromChatInstructions() {
        assertEquals("hello", LanGateway.extractVoxUserPayload("Translate \"hello\" to French. Output only the translation.", false));
        // system 已有指令时，user 整段都视为待翻译正文
        assertEquals("你好，世界", LanGateway.extractVoxUserPayload("你好，世界", true));
        assertEquals("Hello world", LanGateway.extractVoxUserPayload("Translate the following to French:\nHello world", false));
        assertEquals("Hello", LanGateway.extractVoxUserPayload("Translate to English: Hello", false));
        assertEquals("普通文本", LanGateway.extractVoxUserPayload("普通文本", false));
    }

    @Test
    public void apiKeyHelpers() {
        assertTrue(LanConfig.keyMatches("ht_abc123", "ht_abc123"));
        assertTrue(LanConfig.keyMatches("ht_abc123", "  ht_abc123 "));
        assertFalse(LanConfig.keyMatches("ht_abc123", "ht_abc124"));
        assertFalse(LanConfig.keyMatches("ht_abc123", ""));
        assertEquals("ht_abc", LanConfig.normalizeBearer("Bearer ht_abc"));
        assertEquals("ht_abc", LanConfig.normalizeBearer("bearer   ht_abc"));
        assertEquals("", LanConfig.normalizeBearer("Basic xxx"));
        assertEquals("", LanConfig.normalizeBearer(null));
        assertEquals("ht_a…c123", LanConfig.maskKey("ht_abcdc123"));
    }
}