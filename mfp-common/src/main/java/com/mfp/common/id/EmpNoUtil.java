package com.mfp.common.id;

/**
 * 工号工具（需求 FR-EMP-01）：
 * - 工号存储为数值，由全局序列逐个递增生成（从 1 开始），永不复用
 * - 展示为 8 位左侧补零字符串，如 1 → "00000001"
 */
public final class EmpNoUtil {

    private EmpNoUtil() {
    }

    public static final int WIDTH = 8;
    public static final long MAX = 99_999_999L;

    /** 展示格式：8 位左侧补零 */
    public static String display(long empNo) {
        return String.format("%0" + WIDTH + "d", empNo);
    }

    /** 解析展示格式为数值；非法格式抛 IllegalArgumentException */
    public static long parse(String display) {
        if (display == null || display.isBlank()) {
            throw new IllegalArgumentException("工号为空");
        }
        String trimmed = display.trim();
        try {
            long v = Long.parseLong(trimmed);
            if (v < 1 || v > MAX) {
                throw new IllegalArgumentException("工号超出范围: " + display);
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("非法工号格式: " + display);
        }
    }

    /** 展示格式校验（允许不带前导零的纯数字） */
    public static boolean isValid(String display) {
        try {
            parse(display);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
