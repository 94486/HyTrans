package com.hytrans.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * DOCX 译文回写器（纯 Java，可 JVM 单测）。
 *
 * <p>就地改写原包 word/document.xml 中 &lt;w:p&gt; 的文本节点，保留段落样式、列表编号、
 * 表格、节属性与页眉页脚等其它 zip 部件；双语对照模式在每个原段落之后复制一个同样式段落放译文。
 * 原文件字节不可用时可用 {@link #writePairs} 生成按段落对照的最小 DOCX。</p>
 */
public final class DocxRewriter {
    public static final long MAX_ZIP_BYTES = 96L * 1024 * 1024;

    private DocxRewriter() {
    }

    public static final class Pair {
        public final String src;
        public final String tgt;

        public Pair(String src, String tgt) {
            this.src = src == null ? "" : src;
            this.tgt = tgt == null ? "" : tgt;
        }
    }

    private static final Pattern PARA = Pattern.compile("(?s)<w:p(?:\\s[^>]*)?>.*?</w:p>");
    private static final Pattern WT = Pattern.compile("(?s)<w:t(\\b[^>]*)>(.*?)</w:t>");
    private static final Pattern WT_OPEN = Pattern.compile("(?s)<w:t(\\b[^>]*)>");
    private static final Pattern PPR = Pattern.compile("(?s)<w:pPr>.*?</w:pPr>");
    private static final Pattern NUMPR = Pattern.compile("(?s)<w:numPr>.*?</w:numPr>");
    private static final Pattern RUN_RPR = Pattern.compile("(?s)<w:r\\b[^>]*>\\s*(<w:rPr>.*?</w:rPr>)");
    private static final Pattern TOKEN = Pattern.compile("(?s)<[^>]*>|[^<]+");

    // ---------- 段落文本提取 ----------

    /** 提取段落内所有 &lt;w:t&gt; 文本，遵循文档顺序。 */
    public static String extractText(String paragraphXml) {
        if (paragraphXml == null) return "";
        StringBuilder sb = new StringBuilder();
        Matcher m = WT.matcher(paragraphXml);
        while (m.find()) sb.append(DocxReader.decodeXml(m.group(2)));
        return sb.toString();
    }

    /** 归一化空白用于段落匹配。 */
    public static String norm(String s) {
        if (s == null) return "";
        return s.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
    }

    // ---------- 回写段落 ----------

    private static String ensurePreserve(String attrs) {
        if (attrs == null) attrs = "";
        if (attrs.toLowerCase(Locale.ROOT).contains("xml:space")) return attrs;
        return attrs + " xml:space=\"preserve\"";
    }

    /** 把段落里第一段 &lt;w:t&gt; 文本替换为译文，其余文本节点清空；保留段落/运行属性。 */
    public static String replaceParagraphText(String paragraph, String text) {
        if (paragraph == null || text == null) return paragraph;
        Matcher open = WT_OPEN.matcher(paragraph);
        if (!open.find()) return paragraph;
        String openAttrs = open.group(1);
        String firstTag = "<w:t" + ensurePreserve(openAttrs) + ">" + OcrDocxWriter.xmlEscape(text) + "</w:t>";
        Matcher m = WT.matcher(paragraph);
        StringBuffer sb = new StringBuffer();
        boolean first = true;
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(first ? firstTag : "<w:t xml:space=\"preserve\"></w:t>"));
            first = false;
        }
        m.appendTail(sb);
        // 原段落没有 <w:t>...</w:t> 但有自闭合 <w:t/> 的罕见情况：直接在第一个自闭合节点后追加一个文本节点
        if (first) {
            return paragraph.replaceFirst("<w:t(\\s[^>]*)?/>", Matcher.quoteReplacement(firstTag));
        }
        return sb.toString();
    }

    /** 以原段落为模板生成译文段落：沿用 pPr（去掉编号避免双语重复编号）与首个 run 的 rPr。 */
    public static String translatedParagraph(String template, String text) {
        if (template == null || text == null) return "";
        int openEnd = template.indexOf('>');
        if (openEnd <= 0) return "";
        String openTag = template.substring(0, openEnd + 1);
        // 清理自闭合开标签异常
        if (openTag.endsWith("/>")) openTag = openTag.substring(0, openTag.length() - 2) + ">";
        String pPr = "";
        Matcher pm = PPR.matcher(template);
        if (pm.find()) pPr = NUMPR.matcher(pm.group()).replaceAll("");
        String rPr = "";
        Matcher rm = RUN_RPR.matcher(template);
        if (rm.find()) rPr = rm.group(1);
        return openTag + pPr + "<w:r>" + rPr
                + "<w:t xml:space=\"preserve\">" + OcrDocxWriter.xmlEscape(text) + "</w:t></w:r></w:p>";
    }

    // ---------- 游标匹配 ----------

    private static final class Cursor {
        final List<Pair> pairs;
        int index = 0;
        int consumed = 0;

        Cursor(List<Pair> pairs) {
            this.pairs = pairs == null ? new ArrayList<Pair>() : pairs;
        }

        String lookup(String paragraphPlain) {
            String key = norm(paragraphPlain);
            if (key.isEmpty()) return null;
            int limit = Math.min(pairs.size(), index + 40);
            for (int i = index; i < limit; i++) {
                Pair p = pairs.get(i);
                if (norm(p.src).equals(key)) {
                    index = i + 1;
                    consumed++;
                    return p.tgt;
                }
            }
            return null;
        }
    }

    /** 仅匹配真正的段落开标签 &lt;w:p&gt; / &lt;w:p ...&gt;，不误伤 &lt;w:pPr&gt;、&lt;w:pBdr&gt; 等属性标签。 */
    private static boolean isParaOpen(String tok) {
        if (tok == null || !tok.startsWith("<w:p") || tok.length() < 5) return false;
        char c = tok.charAt(4);
        return c == '>' || c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    /**
     * 按顺序处理所有顶层 &lt;w:p&gt;：保留原段落 XML 结构，只改写内部的 &lt;w:t&gt;。
     * 使用标签 token 扫描并维护段落深度，避免非贪婪正则在嵌套文本框段落上截断 XML。
     */
    static String rewriteXml(String xml, Cursor cursor, boolean bilingual) {
        StringBuilder out = new StringBuilder(xml.length() + 1024);
        Matcher tm = TOKEN.matcher(xml);
        StringBuilder para = null;
        int pDepth = 0;
        while (tm.find()) {
            String tok = tm.group();
            if (para == null) {
                if (isParaOpen(tok)) {
                    if (tok.endsWith("/>")) {
                        out.append(tok);
                    } else {
                        para = new StringBuilder();
                        para.append(tok);
                        pDepth = 1;
                    }
                } else {
                    out.append(tok);
                }
            } else {
                para.append(tok);
                if (isParaOpen(tok) && !tok.endsWith("/>")) {
                    pDepth++;
                } else if (tok.equals("</w:p>")) {
                    pDepth--;
                    if (pDepth == 0) {
                        String orig = para.toString();
                        String plain = extractText(orig);
                        String tgt = cursor.lookup(plain);
                        if (tgt == null || tgt.isEmpty()) {
                            out.append(orig);
                        } else if (bilingual) {
                            out.append(orig).append(translatedParagraph(orig, tgt));
                        } else {
                            out.append(replaceParagraphText(orig, tgt));
                        }
                        para = null;
                    }
                }
            }
        }
        if (para != null) out.append(para); // 异常截断时原样吐回，尽量不破坏输出
        return out.toString();
    }

    // ---------- 包读写 ----------

    /** 回写原 DOCX；其它部件（样式、主题、媒体、页眉页脚等）原样复制。 */
    public static void rewrite(InputStream originalDocx, OutputStream out, List<Pair> pairs, boolean bilingual)
            throws IOException {
        if (originalDocx == null) throw new IOException("缺少原始文档");
        Map<String, byte[]> entries = new LinkedHashMap<>();
        long total = 0;
        try (ZipInputStream zis = new ZipInputStream(originalDocx)) {
            ZipEntry ze;
            byte[] buf = new byte[16384];
            while ((ze = zis.getNextEntry()) != null) {
                if (ze.isDirectory()) continue;
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                int n;
                while ((n = zis.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_ZIP_BYTES) throw new IOException("文档过大，无法回写");
                    bos.write(buf, 0, n);
                }
                entries.put(ze.getName(), bos.toByteArray());
            }
        }
        byte[] doc = entries.get("word/document.xml");
        if (doc == null) throw new IOException("docx 内未找到正文 document.xml");
        Cursor cursor = new Cursor(pairs);
        String xml = new String(doc, StandardCharsets.UTF_8);
        String rewritten = rewriteXml(xml, cursor, bilingual);
        entries.put("word/document.xml", rewritten.getBytes(StandardCharsets.UTF_8));

        ZipOutputStream zos = new ZipOutputStream(out);
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            ZipEntry ne = new ZipEntry(e.getKey());
            // 保留原压缩方式：document.xml 用 DEFLATED 即可，其它默认 DEFLATED 兼容性良好
            zos.putNextEntry(ne);
            zos.write(e.getValue());
            zos.closeEntry();
        }
        zos.finish();
    }

    /** 原文件字节可用时优先回写以保留格式；失败则退回生成的最小 DOCX。 */
    public static void rewriteOrGenerate(byte[] originalDocx, OutputStream out, List<Pair> pairs, boolean bilingual)
            throws IOException {
        boolean done = false;
        if (originalDocx != null && originalDocx.length > 0) {
            ByteArrayOutputStream probe = new ByteArrayOutputStream();
            try {
                rewrite(new ByteArrayInputStream(originalDocx), probe, pairs, bilingual);
                out.write(probe.toByteArray());
                done = true;
            } catch (Exception ignored) {
                // 原包损坏/非标准包时退回生成模式
            }
        }
        if (!done) writePairs(out, pairs, bilingual);
    }

    /** 生成按段落对照的最小有效 DOCX（缺少原始 docx 时使用）。 */
    public static void writePairs(OutputStream out, List<Pair> pairs, boolean bilingual) throws IOException {
        StringBuilder body = new StringBuilder();
        body.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
        if (pairs != null) {
            for (Pair p : pairs) {
                if (p == null) continue;
                if (bilingual) {
                    appendStyledPara(body, p.src, "6B7280", true);
                    appendStyledPara(body, p.tgt, null, false);
                } else {
                    appendStyledPara(body, p.tgt, null, false);
                }
            }
        }
        body.append("<w:sectPr/></w:body></w:document>");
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
        zos.write(body.toString().getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
        zos.finish();
    }

    private static void appendStyledPara(StringBuilder sb, String text, String colorHex, boolean italic) {
        String[] lines = String.valueOf(text == null ? "" : text).replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        for (String line : lines) {
            sb.append("<w:p><w:r><w:rPr>");
            sb.append("<w:rFonts w:eastAsia=\"Microsoft YaHei\" w:ascii=\"Arial\" w:hAnsi=\"Arial\"/>");
            // OOXML 顺序：rFonts -> i -> color -> sz
            if (italic) sb.append("<w:i/>");
            if (colorHex != null) sb.append("<w:color w:val=\"").append(colorHex).append("\"/>");
            sb.append("<w:sz w:val=\"22\"/></w:rPr><w:t xml:space=\"preserve\">")
                    .append(OcrDocxWriter.xmlEscape(line)).append("</w:t></w:r></w:p>");
        }
    }
}