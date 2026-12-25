package com.hytrans.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** 读取 .docx 正文 XML 并转为纯文本（纯 Java，可 JVM 单测）。 */
public final class DocxReader {
    public static final long MAX_XML_BYTES = 32L * 1024 * 1024;

    private DocxReader() {
    }

    public static String read(InputStream in) throws IOException {
        return read(in, MAX_XML_BYTES);
    }

    public static String read(InputStream in, long maxXmlBytes) throws IOException {
        if (in == null) throw new IOException("无法读取文件");
        try (ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                if (!"word/document.xml".equals(ze.getName())) continue;
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                long total = 0;
                int n;
                while ((n = zis.read(buf)) > 0) {
                    total += n;
                    // 限制正文 XML 大小，防止压缩炸弹把内存撑爆
                    if (total > maxXmlBytes) throw new IOException("docx 正文过大（超过 32 MB）");
                    bos.write(buf, 0, n);
                }
                String xml = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                String x = xml.replaceAll("(?i)<w:tab[^>]*/>", "\t")
                        .replaceAll("(?i)<w:br[^>]*/>", "\n")
                        .replaceAll("(?i)</w:p>", "\n")
                        .replaceAll("(?i)</w:tc>", "\t");
                x = x.replaceAll("<[^>]+>", "");
                return decodeXml(x);
            }
            throw new IOException("docx 内未找到正文 document.xml");
        }
    }

    public static String decodeXml(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '&') {
                int semi = s.indexOf(';', i + 1);
                if (semi > i && semi - i <= 10) {
                    String ent = s.substring(i + 1, semi);
                    String rep = null;
                    if ("amp".equals(ent)) rep = "&";
                    else if ("lt".equals(ent)) rep = "<";
                    else if ("gt".equals(ent)) rep = ">";
                    else if ("quot".equals(ent)) rep = "\"";
                    else if ("apos".equals(ent)) rep = "'";
                    else if ("nbsp".equals(ent)) rep = " ";
                    else if (ent.startsWith("#x") || ent.startsWith("#X")) {
                        try {
                            rep = new String(Character.toChars(Integer.parseInt(ent.substring(2), 16)));
                        } catch (Exception ignored) {
                        }
                    } else if (ent.startsWith("#")) {
                        try {
                            rep = new String(Character.toChars(Integer.parseInt(ent.substring(1))));
                        } catch (Exception ignored) {
                        }
                    }
                    if (rep != null) {
                        sb.append(rep);
                        i = semi + 1;
                        continue;
                    }
                }
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }
}
