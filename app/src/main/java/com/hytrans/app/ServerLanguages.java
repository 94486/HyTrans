package com.hytrans.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 局域网服务端使用的语言表与校验（纯 Java，可 JVM 单测）。
 * 与 app.js 的 LANGUAGES / VOX_SUPPORTED / VOX_CODE_MAP 保持语义一致。
 */
public final class ServerLanguages {
    private ServerLanguages() {}

    /** code -> 中文显示名（顺序与 app.js LANGUAGES 一致）。 */
    private static final Map<String, String> ALL = new LinkedHashMap<>();
    private static final Set<String> VOX = new HashSet<>(Arrays.asList(
            "ar", "bn", "cs", "de", "en", "es", "fa", "fr", "gu", "he", "hi", "id", "it", "ja",
            "km", "ko", "mr", "ms", "my", "nl", "pl", "pt", "ru", "ta", "te", "th", "tr", "uk",
            "ur", "vi", "zh-CN", "zh-TW", "tl"));

    static {
        String[][] table = {
                {"zh-CN", "简体中文"}, {"zh-TW", "繁体中文"}, {"yue", "粤语"}, {"en", "英语"},
                {"ja", "日语"}, {"ko", "韩语"}, {"fr", "法语"}, {"de", "德语"},
                {"es", "西班牙语"}, {"pt", "葡萄牙语"}, {"ru", "俄语"}, {"ar", "阿拉伯语"},
                {"th", "泰语"}, {"vi", "越南语"}, {"id", "印度尼西亚语"}, {"ms", "马来语"},
                {"tl", "菲律宾语"}, {"hi", "印地语"}, {"bn", "孟加拉语"}, {"ur", "乌尔都语"},
                {"ta", "泰米尔语"}, {"te", "泰卢固语"}, {"ml", "马拉雅拉姆语"}, {"mr", "马拉地语"},
                {"gu", "古吉拉特语"}, {"pa", "旁遮普语"}, {"ne", "尼泊尔语"}, {"si", "僧伽罗语"},
                {"km", "高棉语"}, {"lo", "老挝语"}, {"my", "缅甸语"}, {"tr", "土耳其语"},
                {"it", "意大利语"}, {"nl", "荷兰语"}, {"pl", "波兰语"}, {"uk", "乌克兰语"},
                {"cs", "捷克语"}, {"sk", "斯洛伐克语"}, {"hu", "匈牙利语"}, {"ro", "罗马尼亚语"},
                {"bg", "保加利亚语"}, {"el", "希腊语"}, {"sv", "瑞典语"}, {"no", "挪威语"},
                {"da", "丹麦语"}, {"fi", "芬兰语"}, {"is", "冰岛语"}, {"he", "希伯来语"},
                {"fa", "波斯语"}, {"ps", "普什图语"}, {"ku", "库尔德语"}, {"az", "阿塞拜疆语"},
                {"kk", "哈萨克语"}, {"uz", "乌兹别克语"}, {"mn", "蒙古语"}, {"bo", "藏语"},
                {"ug", "维吾尔语"}, {"sw", "斯瓦希里语"}, {"am", "阿姆哈拉语"}, {"af", "南非荷兰语"},
                {"ha", "豪萨语"}, {"yo", "约鲁巴语"}, {"zu", "祖鲁语"}, {"sr", "塞尔维亚语"},
                {"hr", "克罗地亚语"}, {"sl", "斯洛文尼亚语"}, {"lt", "立陶宛语"}, {"lv", "拉脱维亚语"},
                {"et", "爱沙尼亚语"}, {"be", "白俄罗斯语"}, {"sq", "阿尔巴尼亚语"}, {"mk", "马其顿语"},
                {"hy", "亚美尼亚语"}, {"ka", "格鲁吉亚语"}, {"mt", "马耳他语"}, {"ga", "爱尔兰语"},
                {"cy", "威尔士语"}, {"lb", "卢森堡语"}
        };
        for (String[] row : table) ALL.put(row[0], row[1]);
    }

    public static int allCount() {
        return ALL.size();
    }

    /** 返回当前版本可用语言 [code, name] 列表（保持 app.js 顺序）。 */
    public static List<String[]> languagesForVariant(boolean voxVariant) {
        List<String[]> out = new ArrayList<>();
        for (Map.Entry<String, String> e : ALL.entrySet()) {
            if (voxVariant && !VOX.contains(e.getKey())) continue;
            out.add(new String[]{e.getKey(), e.getValue()});
        }
        return out;
    }

    public static boolean isSupported(boolean voxVariant, String code) {
        if (code == null || code.isEmpty()) return false;
        if (!ALL.containsKey(code)) return false;
        return !voxVariant || VOX.contains(code);
    }

    public static boolean isValidAllCode(String code) {
        return code != null && ALL.containsKey(code);
    }

    /** 中文显示名；未知返回原 code。 */
    public static String nameOf(String code) {
        String n = code == null ? null : ALL.get(code);
        return n == null ? (code == null ? "" : code) : n;
    }

    /** VoxNexus CLI 语言代码映射：zh-CN→zh-Hans、zh-TW→zh-Hant、tl→fil。 */
    public static String voxCode(String appCode) {
        if (appCode == null) return "";
        switch (appCode) {
            case "zh-CN":
                return "zh-Hans";
            case "zh-TW":
                return "zh-Hant";
            case "tl":
                return "fil";
            default:
                return appCode;
        }
    }

    public static List<String> allCodes() {
        return Collections.unmodifiableList(new ArrayList<>(ALL.keySet()));
    }
}
