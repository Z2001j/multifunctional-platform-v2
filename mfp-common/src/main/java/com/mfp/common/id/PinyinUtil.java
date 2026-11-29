package com.mfp.common.id;

import com.github.promeg.pinyinhelper.Pinyin;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 姓名拼音工具（需求 FR-EMP-01）：
 * - 长工号 = 姓名拼音（小写，空格分隔）+ 空格 + 8位工号
 * - 短工号 = 姓氏拼音首字母 + 8位工号（工号全局唯一递增 → 短工号天然唯一，无需冲突处理）
 * - 姓氏多音字按《姓氏拼音校正表》取姓的读音（可扩展）
 */
public final class PinyinUtil {

    private PinyinUtil() {
    }

    /**
     * 姓氏多音字校正表（常见多音姓，单字）。
     * 维护说明：新增姓氏直接追加条目；复合姓（如 尉迟/万俟）按首字处理并人工复核。
     */
    private static final Map<Character, String> SURNAME_TONE = new LinkedHashMap<>();

    static {
        // 初始化完整词库（含生僻字），失败时降级为基础词库
        try {
            Object dict = Class.forName("com.github.promeg.tinypinyin.lexicons.java.cncity.CnCityDict")
                    .getDeclaredConstructor().newInstance();
            Pinyin.init(Pinyin.newConfig().with((com.github.promeg.pinyinhelper.PinyinDict) dict));
        } catch (Throwable t) {
            // 基础词库仍可用
        }
        SURNAME_TONE.put('单', "shan");
        SURNAME_TONE.put('曾', "zeng");
        SURNAME_TONE.put('仇', "qiu");
        SURNAME_TONE.put('解', "xie");
        SURNAME_TONE.put('区', "ou");
        SURNAME_TONE.put('查', "zha");
        SURNAME_TONE.put('盖', "ge");
        SURNAME_TONE.put('乐', "yue");
        SURNAME_TONE.put('朴', "piao");
        SURNAME_TONE.put('覃', "qin");
        SURNAME_TONE.put('缪', "miao");
        SURNAME_TONE.put('燕', "yan");
        SURNAME_TONE.put('繁', "po");
        SURNAME_TONE.put('员', "yun");
        SURNAME_TONE.put('折', "she");
        SURNAME_TONE.put('翟', "zhai");
        SURNAME_TONE.put('秘', "bi");
        SURNAME_TONE.put('冼', "xian");
        SURNAME_TONE.put('阙', "que");
        SURNAME_TONE.put('句', "gou");
        SURNAME_TONE.put('阚', "kan");
        SURNAME_TONE.put('都', "du");
        SURNAME_TONE.put('种', "chong");
        SURNAME_TONE.put('召', "shao");
        SURNAME_TONE.put('乜', "nie");
    }

    /** 姓名全拼，小写，字间空格分隔。如 张三 → "zhang san" */
    public static String namePinyin(String name) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (sb.length() > 0) {
                sb.append(' ');
            }
            if (i == 0) {
                sb.append(surnamePinyin(name));
            } else if (isChinese(c)) {
                sb.append(Pinyin.toPinyin(c).toLowerCase());
            } else {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    /** 姓氏拼音（多音字校正后），小写。如 曾 → "zeng" */
    public static String surnamePinyin(String name) {
        if (name == null || name.isEmpty()) {
            return "";
        }
        char first = name.charAt(0);
        String fixed = SURNAME_TONE.get(first);
        if (fixed != null) {
            return fixed;
        }
        if (isChinese(first)) {
            return Pinyin.toPinyin(first).toLowerCase();
        }
        return String.valueOf(Character.toLowerCase(first));
    }

    /** 姓氏拼音首字母（短工号前缀），小写。如 曾 → "z" */
    public static String surnameInitial(String name) {
        String p = surnamePinyin(name);
        return p.isEmpty() ? "" : p.substring(0, 1);
    }

    /** 短工号 = 姓首字母 + 8位工号 */
    public static String shortNo(String name, long empNo) {
        return surnameInitial(name) + EmpNoUtil.display(empNo);
    }

    /** 长工号 = 姓名拼音 + 空格 + 8位工号 */
    public static String longNo(String name, long empNo) {
        return namePinyin(name) + " " + EmpNoUtil.display(empNo);
    }

    private static boolean isChinese(char c) {
        return Pinyin.isChinese(c);
    }
}
