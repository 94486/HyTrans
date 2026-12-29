package com.hytrans.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.DocumentBuilderFactory;

public class DocxRewriterTest {
    private static final String DOC_XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>"
            // 带样式 + 编号 + 段落边框的标题/列表段落
            + "<w:p w:rsidR=\"00AA\"><w:pPr><w:pStyle w:val=\"ListParagraph\"/><w:pBdr><w:bottom w:val=\"single\"/></w:pBdr>"
            + "<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"1\"/></w:numPr></w:pPr>"
            + "<w:r><w:rPr><w:b/></w:rPr><w:t>Hello</w:t></w:r><w:r><w:t xml:space=\"preserve\"> world &amp; friends</w:t></w:r></w:p>"
            + "<w:p><w:r><w:t>Second paragraph</w:t></w:r></w:p>"
            // 表格单元格里的段落
            + "<w:tbl><w:tr><w:tc><w:tcPr><w:tcW w:w=\"2000\"/></w:tcPr><w:p><w:r><w:t>Cell A</w:t></w:r></w:p></w:tc>"
            + "<w:tc><w:p><w:r><w:t>Cell B</w:t></w:r></w:p></w:tc></w:tr></w:tbl>"
            + "<w:sectPr/></w:body></w:document>";

    private static byte[] sampleDocx() throws Exception {
        Map<String, String> parts = new LinkedHashMap<>();
        parts.put("[Content_Types].xml", "<?xml version=\"1.0\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"/>");
        parts.put("_rels/.rels", "<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"/>");
        parts.put("word/document.xml", DOC_XML);
        parts.put("word/header1.xml", "<?xml version=\"1.0\"?><w:hdr xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:p><w:r><w:t>Keep Header</w:t></w:r></w:p></w:hdr>");
        parts.put("word/styles.xml", "<?xml version=\"1.0\"?><w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"/>");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zos = new ZipOutputStream(bos);
        for (Map.Entry<String, String> e : parts.entrySet()) {
            zos.putNextEntry(new ZipEntry(e.getKey()));
            zos.write(e.getValue().getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        zos.finish();
        return bos.toByteArray();
    }

    private static Map<String, String> unzip(byte[] docx) throws Exception {
        Map<String, String> out = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(docx))) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = zis.read(buf)) > 0) bos.write(buf, 0, n);
                out.put(ze.getName(), new String(bos.toByteArray(), StandardCharsets.UTF_8));
            }
        }
        return out;
    }

    private static List<DocxRewriter.Pair> pairs() {
        List<DocxRewriter.Pair> list = new ArrayList<>();
        list.add(new DocxRewriter.Pair("Hello world & friends", "你好世界与朋友们"));
        list.add(new DocxRewriter.Pair("Second paragraph", "第二段"));
        list.add(new DocxRewriter.Pair("Cell A", "单元格甲"));
        list.add(new DocxRewriter.Pair("Cell B", "单元格乙"));
        return list;
    }

    private static void assertWellFormed(String xml) throws Exception {
        DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void translationOnlyPreservesStylesTablesAndHeader() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocxRewriter.rewrite(new ByteArrayInputStream(sampleDocx()), out, pairs(), false);
        Map<String, String> parts = unzip(out.toByteArray());
        String doc = parts.get("word/document.xml");
        assertWellFormed(doc);
        assertTrue(doc.contains("你好世界与朋友们"));
        assertTrue(doc.contains("第二段"));
        assertTrue(doc.contains("单元格甲"));
        assertTrue(doc.contains("单元格乙"));
        assertFalse(doc.contains("Hello world"));
        // 段落样式、编号、表格结构、run 加粗格式仍在
        assertTrue(doc.contains("w:pStyle w:val=\"ListParagraph\""));
        assertTrue(doc.contains("<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"1\"/></w:numPr>"));
        assertTrue(doc.contains("<w:b/>"));
        assertTrue(doc.contains("<w:tbl>"));
        assertTrue(doc.contains("<w:tcW w:w=\"2000\"/>"));
        // 页眉、样式部件原样保留
        assertEquals(sampleHeader(), parts.get("word/header1.xml"));
        assertTrue(parts.containsKey("word/styles.xml"));
        // 第一段原有两个 <w:t>：首个写入译文，第二个清空，不残留原文
        assertTrue(doc.contains("xml:space=\"preserve\"></w:t>"));
        assertFalse(doc.contains("&amp; friends"));
    }

    @Test
    public void bilingualDuplicatesParagraphsWithoutDuplicatingNumbering() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocxRewriter.rewrite(new ByteArrayInputStream(sampleDocx()), out, pairs(), true);
        Map<String, String> parts = unzip(out.toByteArray());
        String doc = parts.get("word/document.xml");
        assertWellFormed(doc);
        assertTrue(doc.contains("Hello"));
        assertTrue(doc.contains("你好世界与朋友们"));
        assertTrue(doc.contains("Second paragraph"));
        assertTrue(doc.contains("第二段"));
        assertTrue(doc.contains("Cell A"));
        assertTrue(doc.contains("单元格甲"));
        assertTrue(doc.contains("Cell B"));
        assertTrue(doc.contains("单元格乙"));
        // 译文段沿用了段落样式与加粗，但去掉编号（避免双语出现双重编号）
        assertEquals(1, count(doc, "<w:numPr>"));
        assertTrue(count(doc, "w:pStyle w:val=\"ListParagraph\"") >= 2);
        assertTrue(count(doc, "<w:b/>") >= 2);
        // 表格结构未被破坏：两格仍在，单元格内段落随双语翻倍
        assertEquals(2, count(doc, "<w:tc>"));
        assertEquals(1, count(doc, "<w:tbl>"));
        assertTrue(doc.contains("</w:tbl>"));
        // 页眉未改动
        assertEquals(sampleHeader(), parts.get("word/header1.xml"));
    }

    @Test
    public void rewriteOrGenerateFallsBackWhenOriginalMissingOrBroken() throws Exception {
        // 原文件缺失：根据 pairs 生成对照 DOCX
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocxRewriter.rewriteOrGenerate(null, out, pairs(), true);
        String text = DocxReader.read(new ByteArrayInputStream(out.toByteArray()));
        assertTrue(text.contains("Hello world & friends"));
        assertTrue(text.contains("你好世界与朋友们"));
        assertTrue(text.contains("Cell B"));
        assertTrue(text.contains("单元格乙"));

        ByteArrayOutputStream out2 = new ByteArrayOutputStream();
        DocxRewriter.rewriteOrGenerate(null, out2, pairs(), false);
        String onlyTgt = DocxReader.read(new ByteArrayInputStream(out2.toByteArray()));
        assertFalse(onlyTgt.contains("Hello world & friends"));
        assertTrue(onlyTgt.contains("你好世界与朋友们"));

        // 原文件损坏（不是 zip）：回退生成，不抛异常
        ByteArrayOutputStream out3 = new ByteArrayOutputStream();
        DocxRewriter.rewriteOrGenerate("not a zip".getBytes(StandardCharsets.UTF_8), out3, pairs(), false);
        assertTrue(DocxReader.read(new ByteArrayInputStream(out3.toByteArray())).contains("第二段"));
    }

    @Test
    public void unmatchedParagraphStaysOriginalAndCursorStillMatchesLater() throws Exception {
        List<DocxRewriter.Pair> p = new ArrayList<>(Arrays.asList(
                new DocxRewriter.Pair("不存在的段落", "不存在译文"),
                new DocxRewriter.Pair("Second paragraph", "第二段")));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocxRewriter.rewrite(new ByteArrayInputStream(sampleDocx()), out, p, false);
        String doc = unzip(out.toByteArray()).get("word/document.xml");
        assertTrue(doc.contains("Hello"));
        assertTrue(doc.contains("第二段"));
        assertFalse(doc.contains("不存在译文"));
    }

    private static String sampleHeader() {
        return "<?xml version=\"1.0\"?><w:hdr xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:p><w:r><w:t>Keep Header</w:t></w:r></w:p></w:hdr>";
    }

    private static int count(String s, String sub) {
        int c = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) { c++; i += sub.length(); }
        return c;
    }
}