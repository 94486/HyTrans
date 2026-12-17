package com.hytrans.app;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * ASR 语言能力与引擎选择的纯逻辑实现，供 AsrController 与单元测试使用。
 * 配置来源为 assets/asr_routes.txt，JS 端通过 Bridge 读取同一份配置。
 */
public final class AsrRouting {
    public static final String DEFAULT_SENSE = "zh-CN,zh-TW,yue,en,ja,ko";
    public static final String DEFAULT_PARAKEET = "bg,hr,cs,da,nl,en,et,fi,fr,de,el,hu,it,lv,lt,mt,pl,pt,ro,sk,sl,es,sv,ru,uk";

    private final Set<String> senseLangs;
    private final Set<String> parakeetLangs;

    private AsrRouting(Set<String> senseLangs, Set<String> parakeetLangs) {
        this.senseLangs = Collections.unmodifiableSet(senseLangs);
        this.parakeetLangs = Collections.unmodifiableSet(parakeetLangs);
    }

    public static AsrRouting defaults() {
        return fromText("");
    }

    public static AsrRouting fromText(String text) {
        String sense = null;
        String parakeet = null;
        if (text != null) {
            for (String raw : text.split("\\r?\\n")) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String key = line.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                String value = line.substring(eq + 1).trim();
                if ("sense".equals(key)) sense = value;
                else if ("parakeet".equals(key)) parakeet = value;
            }
        }
        return new AsrRouting(parseSet(sense == null ? DEFAULT_SENSE : sense),
                parseSet(parakeet == null ? DEFAULT_PARAKEET : parakeet));
    }

    private static Set<String> parseSet(String csv) {
        Set<String> out = new LinkedHashSet<>();
        if (csv == null) return out;
        for (String part : csv.split(",")) {
            String code = part.trim();
            if (!code.isEmpty()) out.add(code);
        }
        return out;
    }

    public Set<String> senseLangs() {
        return senseLangs;
    }

    public Set<String> parakeetLangs() {
        return parakeetLangs;
    }

    public boolean supportsSense(String lang) {
        return lang != null && !lang.isEmpty() && senseLangs.contains(lang);
    }

    public boolean supportsParakeet(String lang) {
        return lang != null && !lang.isEmpty() && parakeetLangs.contains(lang);
    }

    public String normalizeParakeetLang(String lang) {
        return supportsParakeet(lang) ? lang : "";
    }

    public String resolve(String engineSetting, String lang, boolean senseReady, boolean parakeetReady) {
        String mode = engineSetting == null ? "auto" : engineSetting.trim().toLowerCase(Locale.ROOT);
        String l = lang == null ? "" : lang.trim();
        boolean sSup = supportsSense(l);
        boolean pSup = supportsParakeet(l);
        if ("parakeet".equals(mode)) {
            if (parakeetReady && pSup) return "parakeet";
            if (senseReady && sSup) return "sensevoice";
            return "none";
        }
        if ("sensevoice".equals(mode)) {
            if (senseReady && sSup) return "sensevoice";
            if (parakeetReady && pSup) return "parakeet";
            return "none";
        }
        if (l.isEmpty()) {
            if (senseReady) return "sensevoice";
            if (parakeetReady) return "parakeet";
            return "none";
        }
        if (senseReady && sSup) return "sensevoice";
        if (parakeetReady && pSup) return "parakeet";
        return "none";
    }
}
