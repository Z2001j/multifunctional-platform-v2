package com.mfp.common.id;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 工号体系单测（需求 FR-EMP-01/03，需求方确认：工号逐个递增不复用 → 短工号天然唯一）
 */
class EmpNoIdTest {

    // ── 工号展示格式：8位补零 ──
    @Test
    void empNo_display_padZero() {
        assertEquals("00000001", EmpNoUtil.display(1));
        assertEquals("00000042", EmpNoUtil.display(42));
        assertEquals("99999999", EmpNoUtil.display(99_999_999L));
    }

    @Test
    void empNo_parse_and_validate() {
        assertEquals(1L, EmpNoUtil.parse("00000001"));
        assertEquals(42L, EmpNoUtil.parse("42"));
        assertTrue(EmpNoUtil.isValid("00000100"));
        assertFalse(EmpNoUtil.isValid("0"));
        assertFalse(EmpNoUtil.isValid("abc"));
        assertFalse(EmpNoUtil.isValid("100000000"));
        assertThrows(IllegalArgumentException.class, () -> EmpNoUtil.parse(null));
    }

    // ── 长工号 = 姓名拼音 + 空格 + 8位工号 ──
    @Test
    void longNo_basic() {
        assertEquals("zhang san 00000001", PinyinUtil.longNo("张三", 1));
        assertEquals("zhao liu 00000004", PinyinUtil.longNo("赵六", 4));
    }

    // ── 多音字姓氏校正 ──
    @Test
    void longNo_surnameTone() {
        assertTrue(PinyinUtil.longNo("曾国藩", 7).startsWith("zeng guo fan 00000007"));
        assertTrue(PinyinUtil.longNo("单田芳", 8).startsWith("shan tian fang 00000008"));
        assertTrue(PinyinUtil.longNo("解晓东", 9).startsWith("xie xiao dong 00000009"));
    }

    // ── 短工号 = 姓首字母 + 工号（天然唯一的关键：工号部分全局唯一） ──
    @Test
    void shortNo_unique_by_empNo() {
        assertEquals("z00000001", PinyinUtil.shortNo("张三", 1));
        assertEquals("z00000004", PinyinUtil.shortNo("赵六", 4));
        // 同姓首字母（张/赵同为 z）但工号不同 → 不冲突（需求方 2026-11-29 确认）
        assertEquals("z00000002", PinyinUtil.shortNo("张四", 2));
    }

    // ── 平台人员ID：1位类型码 + 10位序列 ──
    @Test
    void personId_format() {
        assertEquals("10000000001", PersonIdUtil.employee(1));
        assertEquals("20000000001", PersonIdUtil.of(PersonIdUtil.TYPE_EXTERNAL, 1));
        assertTrue(PersonIdUtil.isValid("10000000001"));
        assertFalse(PersonIdUtil.isValid("9999999999999"));
        assertFalse(PersonIdUtil.isValid("30000000001"));
        assertThrows(IllegalArgumentException.class, () -> PersonIdUtil.employee(0));
    }
}
