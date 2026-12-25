package com.hytrans.app;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 生成 OCR 译文 DOCX（最小有效 OOXML 包），纯 Java 实现，便于单元测试。 */
public final class OcrDocxWriter {
    private OcrDocxWriter() {
    }

    public static String xmlEscape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static void appendParagraph(StringBuilder sb, String text, boolean bold) {
        // OOXML CT_RPr 对子元素顺序敏感：rFonts -> b -> sz（顺序错误会导致 Word 提示文档损坏）
        sb.append("<w:p><w:r><w:rPr>");
        sb.append("<w:rFonts w:eastAsia=\"Microsoft YaHei\" w:ascii=\"Arial\" w:hAnsi=\"Arial\"/>");
        if (bold) sb.append("<w:b/><w:sz w:val=\"28\"/>");
        sb.append("</w:rPr><w:t xml:space=\"preserve\">").append(xmlEscape(text)).append("</w:t></w:r></w:p>");
    }

    private static void appendLines(StringBuilder sb, String text) {
        if (text == null || text.isEmpty()) return;
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        for (String line : lines) appendParagraph(sb, line, false);
    }

    public static String buildDocumentXml(String source, String translation) {
        StringBuilder body = new StringBuilder();
        body.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
        appendParagraph(body, "OCR 翻译", true);
        appendParagraph(body, "原文", true);
        appendLines(body, source);
        if (translation != null && !translation.isEmpty()) {
            appendParagraph(body, "译文", true);
            appendLines(body, translation);
        }
        body.append("<w:sectPr/></w:body></w:document>");
        return body.toString();
    }

    public static void write(OutputStream out, String source, String translation) throws IOException {
        ZipOutputStream zos = new ZipOutputStream(out);
        zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
        zos.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "</Types>").getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
        zos.putNextEntry(new ZipEntry("_rels/.rels"));
        zos.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                + "</Relationships>").getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
        zos.putNextEntry(new ZipEntry("word/document.xml"));
        zos.write(buildDocumentXml(source, translation).getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
        zos.finish();
    }
}
