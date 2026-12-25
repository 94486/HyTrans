package com.hytrans.app;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class DocxReaderTest {
    private static byte[] docx(String xml) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.putNextEntry(new ZipEntry("word/document.xml"));
            zos.write(xml.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return bos.toByteArray();
    }

    @Test
    public void extractsTextFromDocumentXml() throws Exception {
        String xml = "<w:document xmlns:w=\"x\"><w:body>"
                + "<w:p><w:r><w:t>第一行</w:t></w:r></w:p>"
                + "<w:p><w:r><w:t>A &amp; B</w:t><w:tab/><w:t>next</w:t><w:br/><w:t>line2</w:t></w:r></w:p>"
                + "</w:body></w:document>";
        String text = DocxReader.read(new ByteArrayInputStream(docx(xml)));
        assertTrue(text.contains("第一行"));
        assertTrue(text.contains("A & B\tnext\nline2"));
    }

    @Test
    public void decodesXmlEntitiesAndNumbers() {
        assertEquals("a & b <c> \"q\" 's' 中 文 &unknown;",
                DocxReader.decodeXml("a &amp; b &lt;c&gt; &quot;q&quot; &apos;s&apos; &#x4E2D; &#25991; &unknown;"));
        assertEquals("", DocxReader.decodeXml(null));
    }

    @Test
    public void missingDocumentXmlFails() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.putNextEntry(new ZipEntry("docProps/core.xml"));
            zos.write("x".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        IOException ex = assertThrows(IOException.class,
                () -> DocxReader.read(new ByteArrayInputStream(bos.toByteArray())));
        assertTrue(ex.getMessage().contains("document.xml"));
        assertThrows(IOException.class, () -> DocxReader.read(null));
    }

    @Test
    public void rejectsOversizedDocumentXml() throws Exception {
        String xml = "<w:document><w:body><w:p><w:r><w:t>abcdefghij</w:t></w:r></w:p></w:body></w:document>";
        IOException ex = assertThrows(IOException.class,
                () -> DocxReader.read(new ByteArrayInputStream(docx(xml)), 8));
        assertTrue(ex.getMessage().contains("docx 正文过大"));
    }
}
