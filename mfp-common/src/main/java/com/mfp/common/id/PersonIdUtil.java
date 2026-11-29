package com.mfp.common.id;

/**
 * 平台人员 ID（需求 FR-EMP-03）：
 * - 11 位数字 = 1 位类型码 + 10 位全局序列（左补零）
 * - 终身不变，是全平台人员数据的唯一关联键；工号变更仅更新该 ID 档案下的工号字段
 * - 类型码：1=员工，2=外部联系人（预留）
 */
public final class PersonIdUtil {

    private PersonIdUtil() {
    }

    public static final int LENGTH = 11;
    public static final String TYPE_EMPLOYEE = "1";
    public static final String TYPE_EXTERNAL = "2";

    /** 由序列值生成平台人员 ID，如 seq=1 → "10000000001" */
    public static String of(String typeCode, long seq) {
        if (seq < 1) {
            throw new IllegalArgumentException("序列必须从 1 开始");
        }
        return typeCode + String.format("%010d", seq);
    }

    public static String employee(long seq) {
        return of(TYPE_EMPLOYEE, seq);
    }

    /** 校验 11 位格式 */
    public static boolean isValid(String id) {
        return id != null && id.length() == LENGTH && id.matches("\\d{11}")
                && (id.startsWith(TYPE_EMPLOYEE) || id.startsWith(TYPE_EXTERNAL));
    }
}
