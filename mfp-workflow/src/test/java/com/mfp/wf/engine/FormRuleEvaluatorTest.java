package com.mfp.wf.engine;

import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.wf.mapper.FormDataMapper;
import com.mfp.wf.mapper.FormDefinitionMapper;
import com.mfp.wf.mapper.ProcessDefinitionMapper;
import com.mfp.wf.mapper.ProcessInstanceMapper;
import com.mfp.wf.service.FormService;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * 前后端共用测试向量 V1~V15（设计与 useFormRules.ts 逐条同构）。
 * 覆盖：基础联动 / 后覆盖前 / 隐藏豁免 / contains / 空值 / 链式 setValue /
 * 循环防护 / 权限裁剪 / CHECKBOX 旧值 / 旧 schema 降级 / 越界列数 / 未知枚举。
 */
class FormRuleEvaluatorTest {

    private final FormService formService = new FormService(
            mock(FormDefinitionMapper.class),
            mock(ProcessDefinitionMapper.class),
            mock(ProcessInstanceMapper.class),
            mock(FormDataMapper.class));

    private static Map<String, Object> schema(String json) {
        return FormRuleEvaluator.parseSchema(json);
    }

    private static Set<String> all(Map<String, Object> s) {
        return FormRuleEvaluator.fieldKeys(s);
    }

    private static Map<String, Object> when(String field, String op, Object value) {
        Map<String, Object> w = new LinkedHashMap<>();
        w.put("field", field);
        w.put("op", op);
        w.put("value", value);
        return w;
    }

    @Test
    void v01_basic_linkage_and_required() {
        Map<String, Object> s = schema("""
                {"fields":[
                  {"key":"applyType","label":"申请类型","type":"SELECT","options":["差旅","办公"]},
                  {"key":"city","label":"出差城市","type":"TEXT"}],
                 "rules":[{"id":"r1","when":{"field":"applyType","op":"eq","value":"差旅"},
                   "then":[{"target":"city","action":"show"},{"target":"city","action":"required"}]}]}
                """);
        Map<String, Object> values = Map.of("applyType", "差旅");
        FormRuleEvaluator.EvaluationResult result = FormRuleEvaluator.evaluate(s, values, all(s));
        assertTrue(result.getEffectiveRequiredKeys().contains("city"));
        assertFalse(result.getHiddenKeys().contains("city"));

        BizException ex = assertThrows(BizException.class,
                () -> FormRuleEvaluator.verifyRequired(s, values, all(s), all(s)));
        assertEquals(ErrorCode.W_FORM_INVALID.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("出差城市"));
        assertDoesNotThrow(() -> FormRuleEvaluator.verifyRequired(
                s, Map.of("applyType", "差旅", "city", "深圳"), all(s), all(s)));
    }

    @Test
    void v02_no_reverse_rule_keeps_required() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"applyType","type":"SELECT","options":["差旅","办公"]},
                  {"key":"city","type":"TEXT","required":true}],
                 "rules":[{"when":{"field":"applyType","op":"eq","value":"差旅"},
                   "then":[{"target":"city","action":"show"},{"target":"city","action":"required"}]}]}
                """);
        FormRuleEvaluator.EvaluationResult result =
                FormRuleEvaluator.evaluate(s, Map.of("applyType", "办公"), all(s));
        assertTrue(result.getEffectiveRequiredKeys().contains("city"), "无反向规则时保持默认必填");
        assertFalse(result.getHiddenKeys().contains("city"));
    }

    @Test
    void v03_later_rule_overrides_earlier() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"a","type":"TEXT"},{"key":"b","type":"TEXT"}],
                 "rules":[
                   {"when":{"field":"a","op":"eq","value":"1"},"then":[{"target":"b","action":"required"}]},
                   {"when":{"field":"a","op":"eq","value":"1"},"then":[{"target":"b","action":"optional"}]}]}
                """);
        FormRuleEvaluator.EvaluationResult result =
                FormRuleEvaluator.evaluate(s, Map.of("a", "1"), all(s));
        assertFalse(result.getEffectiveRequiredKeys().contains("b"));
    }

    @Test
    void v04_hidden_required_is_exempt() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"a","type":"TEXT"},{"key":"city","type":"TEXT","required":true}],
                 "rules":[{"when":{"field":"a","op":"eq","value":"1"},
                   "then":[{"target":"city","action":"hide"}]}]}
                """);
        FormRuleEvaluator.EvaluationResult result =
                FormRuleEvaluator.evaluate(s, Map.of("a", "1"), all(s));
        assertTrue(result.getHiddenKeys().contains("city"));
        assertFalse(result.getEffectiveRequiredKeys().contains("city"));
        // 隐藏字段即使缺值也不误判
        assertDoesNotThrow(() -> FormRuleEvaluator.verifyRequired(
                s, Map.of("a", "1"), all(s), all(s)));
    }

    @Test
    void v05_contains_checkbox_membership() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"costItems","type":"CHECKBOX","options":["交通","住宿","餐饮"]},
                  {"key":"city","type":"TEXT"}],
                 "rules":[{"when":{"field":"costItems","op":"contains","value":"住宿"},
                   "then":[{"target":"city","action":"required"}]}]}
                """);
        assertEquals(Boolean.TRUE, FormRuleEvaluator.evalOp(
                when("costItems", "contains", "住宿"),
                Map.of("costItems", List.of("交通", "住宿")), "CHECKBOX"));
        assertEquals(Boolean.FALSE, FormRuleEvaluator.evalOp(
                when("costItems", "contains", "餐饮"),
                Map.of("costItems", List.of("交通", "住宿")), "CHECKBOX"));
        assertTrue(FormRuleEvaluator.evaluate(s,
                Map.of("costItems", List.of("交通", "住宿")), all(s))
                .getEffectiveRequiredKeys().contains("city"));
    }

    @Test
    void v06_contains_text_substring() {
        assertEquals(Boolean.TRUE, FormRuleEvaluator.evalOp(
                when("remark", "contains", "报销"),
                Map.of("remark", "差旅报销说明"), "TEXT"));
        assertEquals(Boolean.FALSE, FormRuleEvaluator.evalOp(
                when("remark", "contains", "借款"),
                Map.of("remark", "差旅报销说明"), "TEXT"));
        // SELECT / RADIO 的 contains 等同 eq
        assertEquals(Boolean.TRUE, FormRuleEvaluator.evalOp(
                when("kind", "contains", "差旅"), Map.of("kind", "差旅"), "SELECT"));
    }

    @Test
    void v07_empty_and_not_empty() {
        assertEquals(Boolean.TRUE, FormRuleEvaluator.evalOp(when("x", "empty", null), Map.of("x", ""), "TEXT"));
        assertEquals(Boolean.TRUE, FormRuleEvaluator.evalOp(when("x", "empty", null), Map.of("x", List.of()), "TEXT"));
        assertEquals(Boolean.TRUE, FormRuleEvaluator.evalOp(when("x", "empty", null), Map.of(), "TEXT"));
        assertEquals(Boolean.FALSE, FormRuleEvaluator.evalOp(when("x", "empty", null), Map.of("x", 0), "TEXT"));
        assertEquals(Boolean.FALSE, FormRuleEvaluator.evalOp(when("x", "empty", null), Map.of("x", false), "TEXT"));
        assertEquals(Boolean.TRUE, FormRuleEvaluator.evalOp(when("x", "notEmpty", null), Map.of("x", 0), "TEXT"));
        assertEquals(Boolean.TRUE, FormRuleEvaluator.evalOp(when("x", "notEmpty", null), Map.of("x", false), "TEXT"));
        // canon 数值去尾零、数组顺序敏感
        assertEquals("1", FormRuleEvaluator.canon(1.0));
        assertEquals("[a|b]", FormRuleEvaluator.canon(List.of("a", "b")));
        assertNotEquals(FormRuleEvaluator.canon(List.of("a", "b")), FormRuleEvaluator.canon(List.of("b", "a")));
    }

    @Test
    void v08_chained_set_value_affects_later_condition() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"A","type":"TEXT"},{"key":"B","type":"TEXT"},{"key":"C","type":"TEXT"}],
                 "rules":[
                   {"when":{"field":"A","op":"eq","value":"x"},"then":[{"target":"B","action":"setValue","value":"v"}]},
                   {"when":{"field":"B","op":"eq","value":"v"},"then":[{"target":"C","action":"required"}]}]}
                """);
        Map<String, Object> values = new LinkedHashMap<>(Map.of("A", "x"));
        FormRuleEvaluator.EvaluationResult result = FormRuleEvaluator.evaluate(s, values, all(s));
        assertEquals("v", FormRuleEvaluator.canon(result.getVirtualValues().get("B")));
        assertTrue(result.getEffectiveRequiredKeys().contains("C"));
        // 后端虚拟值绝不回写 candidate（不持久化）
        assertFalse(values.containsKey("B"));
        assertThrows(BizException.class, () -> FormRuleEvaluator.verifyRequired(s, values, all(s), all(s)));
    }

    @Test
    void v09_cycle_is_bounded() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"A","type":"TEXT"},{"key":"B","type":"TEXT"}],
                 "rules":[
                   {"when":{"field":"A","op":"eq","value":"1"},"then":[{"target":"B","action":"setValue","value":"2"}]},
                   {"when":{"field":"B","op":"eq","value":"2"},"then":[{"target":"A","action":"setValue","value":"1"}]}]}
                """);
        FormRuleEvaluator.EvaluationResult first =
                FormRuleEvaluator.evaluate(s, Map.of("A", "1"), all(s));
        FormRuleEvaluator.EvaluationResult second =
                FormRuleEvaluator.evaluate(s, Map.of("A", "1"), all(s));
        // 4 轮内冻结：重复求值结果一致，不卡死
        assertEquals(first.getVirtualValues(), second.getVirtualValues());
        assertTrue(Set.of("1", "2").contains(FormRuleEvaluator.canon(first.getVirtualValues().get("A"))));
        assertTrue(Set.of("1", "2").contains(FormRuleEvaluator.canon(first.getVirtualValues().get("B"))));
    }

    @Test
    void v10_cropped_condition_field_skips_whole_rule() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"secret","type":"TEXT"},{"key":"city","type":"TEXT"}],
                 "rules":[{"when":{"field":"secret","op":"eq","value":"1"},
                   "then":[{"target":"city","action":"required"}]}]}
                """);
        FormRuleEvaluator.EvaluationResult result =
                FormRuleEvaluator.evaluate(s, Map.of("secret", "1"), Set.of("city"));
        assertFalse(result.getEffectiveRequiredKeys().contains("city"), "被裁剪字段不能触发联动");
    }

    @Test
    void v11_cropped_action_target_cannot_be_revived() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"A","type":"TEXT"},{"key":"secret","type":"TEXT"}],
                 "rules":[{"when":{"field":"A","op":"eq","value":"1"},
                   "then":[{"target":"secret","action":"show"},
                     {"target":"secret","action":"setValue","value":"x"},
                     {"target":"secret","action":"required"}]}]}
                """);
        FormRuleEvaluator.EvaluationResult result =
                FormRuleEvaluator.evaluate(s, Map.of("A", "1"), Set.of("A"));
        assertNull(result.getVirtualValues().get("secret"), "裁剪目标不可被 setValue 写入");
        assertFalse(result.getEffectiveRequiredKeys().contains("secret"));
        assertFalse(result.getHiddenKeys().contains("secret"), "裁剪字段不参与求值，不产生隐藏状态");
    }

    @Test
    void v12_checkbox_legacy_scalar_is_coerced() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"flag","type":"TEXT"},
                  {"key":"costItems","type":"CHECKBOX","options":["交通","住宿","餐饮"]}],
                 "rules":[{"when":{"field":"flag","op":"eq","value":"1"},
                   "then":[{"target":"costItems","action":"setValue","value":["住宿"]}]}]}
                """);
        assertEquals(List.of("交通"), FormRuleEvaluator.coerceCheckbox("交通"));
        FormRuleEvaluator.EvaluationResult result = FormRuleEvaluator.evaluate(
                s, Map.of("flag", "1", "costItems", "交通"), all(s));
        assertEquals(List.of("住宿"), result.getVirtualValues().get("costItems"));
    }

    @Test
    void v13_legacy_schema_degrades() {
        Map<String, Object> s = schema("""
                {"fields":[{"key":"x","label":"X","type":"TEXT"}]}
                """);
        assertEquals(Set.of("x"), all(s));
        FormRuleEvaluator.EvaluationResult result = FormRuleEvaluator.evaluate(s, Map.of(), all(s));
        assertTrue(result.getEffectiveRequiredKeys().isEmpty());
        assertTrue(result.getHiddenKeys().isEmpty());
        assertDoesNotThrow(() -> formService.validateSchema("""
                {"fields":[{"key":"x","label":"X","type":"TEXT"}]}
                """));
    }

    @Test
    void v14_out_of_range_columns_rejected_on_save() {
        String bad = """
                {"layout":{"columns":9},"fields":[{"key":"x","type":"TEXT"}]}
                """;
        String zero = """
                {"layout":{"columns":0},"fields":[{"key":"x","type":"TEXT"}]}
                """;
        assertThrows(BizException.class, () -> formService.validateSchema(bad));
        assertThrows(BizException.class, () -> formService.validateSchema(zero));
        // 运行时求值忽略 layout（前端 normalizeSchema 才做钳制：9→4 / 0→1 / '3'→3）
        assertDoesNotThrow(() -> FormRuleEvaluator.evaluate(schema(bad), Map.of(), all(schema(bad))));
    }

    @Test
    void v15_unknown_enum_skipped_at_runtime_rejected_on_save() {
        String unknown = """
                {"fields":[
                  {"key":"A","type":"TEXT"},
                  {"key":"rich","type":"RICH_TEXT"},
                  {"key":"target","type":"TEXT"}],
                 "rules":[
                   {"when":{"field":"A","op":"gt","value":"1"},
                     "then":[{"target":"target","action":"show"}]},
                   {"when":{"field":"A","op":"eq","value":"1"},
                     "then":[{"target":"rich","action":"setValue","value":"x"},
                       {"target":"target","action":"disable"}]}]}
                """;
        Map<String, Object> s = schema(unknown);
        FormRuleEvaluator.EvaluationResult result = FormRuleEvaluator.evaluate(s, Map.of("A", "1"), all(s));
        assertNull(result.getVirtualValues().get("rich"), "未知类型忽略 setValue");
        assertFalse(result.getHiddenKeys().contains("target"), "未知 action 忽略");
        assertNull(FormRuleEvaluator.evalOp(when("A", "gt", "1"), Map.of("A", "2"), "TEXT"), "未知 op 跳整条规则");

        BizException ex = assertThrows(BizException.class, () -> formService.validateSchema(unknown));
        assertTrue(ex.getMessage().contains("不受支持"));
    }
}
