package com.hytrans.app;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OcrDocxWriterTest {
    @Test
    public void escapesXml() {
        assertEquals("a &amp; b &lt;c&gt; &quot;q&quot; &apos;s&apos;", OcrDocxWriter.xmlEscape("a & b <c> \"q\" 's'"));
        assertEquals("", OcrDocxWriter.xmlEscape(null));
    }

    @Test
    public void buildsDocumentWithSourceAndTranslation() {
        String xml = OcrDocxWriter.buildDocumentXml("第一行\nA & B", "Line 1\nLine 2");
        assertTrue(xml.contains("OCR 翻译"));
        assertTrue(xml.contains("<w:t xml:space=\"preserve\">原文</w:t>"));
        assertTrue(xml.contains("<w:t xml:space=\"preserve\">译文</w:t>"));
        assertTrue(xml.contains("第一行"));
        assertTrue(xml.contains("A &amp; B"));
        assertTrue(xml.contains("Line 1"));
        assertTrue(xml.contains("Line 2"));
        assertTrue(xml.endsWith("</w:document>"));
    }

    @Test
    public void omitsTranslationSectionWhenEmpty() {
        String xml = OcrDocxWriter.buildDocumentXml("src", "");
        assertTrue(xml.contains("<w:t xml:space=\"preserve\">原文</w:t>"));
        assertFalse(xml.contains("<w:t xml:space=\"preserve\">译文</w:t>"));
    }

    @Test
    public void writesValidZipPackage() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        OcrDocxWriter.write(bos, "原文<测试>", "translated");
        Map<String, String> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bos.toByteArray()))) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while ((n = zis.read(buf)) > 0) out.write(buf, 0, n);
                entries.put(ze.getName(), new String(out.toByteArray(), StandardCharsets.UTF_8));
            }
        }
        assertEquals(3, entries.size());
        assertTrue(entries.containsKey("[Content_Types].xml"));
        assertTrue(entries.containsKey("_rels/.rels"));
        assertTrue(entries.get("word/document.xml").contains("原文&lt;测试&gt;"));
        assertTrue(entries.get("word/document.xml").contains("translated"));
    }
}
