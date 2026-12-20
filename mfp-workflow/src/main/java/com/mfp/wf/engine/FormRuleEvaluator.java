package com.mfp.wf.engine;

import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.json.JsonUtil;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 表单联动规则求值器（V1.2，纯静态工具，无 Spring 依赖）
 *
 * 与前端 useFormRules.ts 逐字同构：canon / isEmpty / coerce / evalOp / evaluate，
 * MAX_PASSES = 4 且用指纹集合防环。差异仅一处：setValue 只写内存副本 state.data，
 * 绝不回写数据库、不改变响应 —— 后端只做「必填复核」，不做显示/隐藏的行为镜像。
 *
 * 权限红线：allowedKeys 来自 FieldPermissionEvaluator；条件字段被裁剪 → 整条规则跳过；
 * 动作目标被裁剪 → 该动作忽略；隐藏字段（visible=false）一律豁免必填，优先级高于静态 required。
 */
public final class FormRuleEvaluator {

    private FormRuleEvaluator() {
    }

    public static final int MAX_PASSES = 4;

    /** 5 个操作符（铁律：不做 else / 禁用 / 只读） */
    public static final Set<String> OPS = Set.of("eq", "ne", "contains", "empty", "notEmpty");

    /** 5 个动作 */
    public static final Set<String> ACTIONS = Set.of("show", "hide", "required", "optional", "setValue");

    /** 受支持的控件类型；未知类型新保存被拒，旧数据渲染端降级为只读文本 */
    public static final Set<String> TYPES = Set.of(
            "TEXT", "TEXTAREA", "AMOUNT", "DATE", "SELECT", "RADIO", "CHECKBOX", "USER", "DEPT", "ATTACHMENT");

    /** 支持 defaultValue / setValue 的类型 */
    public static final Set<String> VALUE_TYPES = Set.of("TEXT", "AMOUNT", "DATE", "SELECT", "RADIO", "CHECKBOX");

    /** 支持 contains 操作符的类型 */
    public static final Set<String> CONTAINS_TYPES = Set.of("TEXT", "TEXTAREA", "SELECT", "RADIO", "CHECKBOX");

    /** 需要配置 options 的类型 */
    public static final Set<String> OPTION_TYPES = Set.of("SELECT", "RADIO", "CHECKBOX");

    /** 求值结果（hiddenKeys 仅用于必填豁免，不持久化、不返回、不过滤数据） */
    public static final class EvaluationResult {
        private final Set<String> hiddenKeys;
        private final Set<String> effectiveRequiredKeys;
        private final Map<String, Object> virtualValues;

        public EvaluationResult(Set<String> hiddenKeys, Set<String> effectiveRequiredKeys,
                                Map<String, Object> virtualValues) {
            this.hiddenKeys = hiddenKeys;
            this.effectiveRequiredKeys = effectiveRequiredKeys;
            this.virtualValues = virtualValues;
        }

        public Set<String> getHiddenKeys() {
            return hiddenKeys;
        }

        public Set<String> getEffectiveRequiredKeys() {
            return effectiveRequiredKeys;
        }

        public Map<String, Object> getVirtualValues() {
            return virtualValues;
        }
    }

    /** 解析 schemaJson；脏 JSON 降级为空 schema（新保存由 FormService 拒绝） */
    public static Map<String, Object> parseSchema(String schemaJson) {
        if (schemaJson == null || schemaJson.isBlank()) return Map.of();
        try {
            Map<String, Object> parsed = JsonUtil.fromJson(schemaJson, Map.class);
            return parsed == null ? Map.of() : parsed;
        } catch (Exception e) {
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> fieldsOf(Map<String, Object> schema) {
        if (schema == null) return List.of();
        Object fields = schema.get("fields");
        if (!(fields instanceof List<?> list)) return List.of();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?>) result.add((Map<String, Object>) o);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> rulesOf(Map<String, Object> schema) {
        if (schema == null) return List.of();
        Object rules = schema.get("rules");
        if (!(rules instanceof List<?> list)) return List.of();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?>) result.add((Map<String, Object>) o);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> actionsOf(Object then) {
        if (!(then instanceof List<?> list)) return List.of();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?>) result.add((Map<String, Object>) o);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOf(Object value) {
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : null;
    }

    /** schema 中的全部字段 key（保持声明顺序） */
    public static Set<String> fieldKeys(Map<String, Object> schema) {
        Set<String> keys = new LinkedHashSet<>();
        for (Map<String, Object> field : fieldsOf(schema)) {
            Object key = field.get("key");
            if (key != null && !String.valueOf(key).isBlank()) keys.add(String.valueOf(key));
        }
        return keys;
    }

    /** 字段类型，缺省 TEXT */
    public static String fieldType(Map<String, Object> field) {
        if (field == null) return "TEXT";
        Object type = field.get("type");
        return type == null || String.valueOf(type).isBlank() ? "TEXT" : String.valueOf(type);
    }

    /** 字段标签，缺省用 key */
    public static String fieldLabel(Map<String, Object> field, String key) {
        Object label = field == null ? null : field.get("label");
        return label == null || String.valueOf(label).isBlank() ? key : String.valueOf(label);
    }

    /**
     * 归一化比较值：null → "∅"；数组 → "[a|b]"（顺序敏感）；
     * 数字 → 去尾零的十进制；其它 → String(v).trim()。
     */
    public static String canon(Object v) {
        if (v == null) return "∅";
        if (v instanceof List<?> list) {
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append('|');
                sb.append(canon(list.get(i)));
            }
            return sb.append(']').toString();
        }
        if (v instanceof Number number) {
            try {
                return new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
            } catch (NumberFormatException e) {
                return String.valueOf(v).trim();
            }
        }
        return String.valueOf(v).trim();
    }

    /** 空值判定：null / '' / [] 为空；数字 0 与布尔 false 不算空 */
    public static boolean isEmpty(Object v) {
        if (v == null) return true;
        if (v instanceof List<?> list) return list.isEmpty();
        return canon(v).isEmpty();
    }

    /** CHECKBOX 旧值兜底：数组→副本；null/''→[]；其它标量→[v] */
    public static List<Object> coerceCheckbox(Object v) {
        if (v == null || v instanceof List<?> list && list.isEmpty()) return new ArrayList<>();
        if (v instanceof List<?> list) return new ArrayList<>(list);
        if (String.valueOf(v).trim().isEmpty()) return new ArrayList<>();
        return new ArrayList<>(List.of(v));
    }

    /** AMOUNT 数字串转 Number（Java 侧用 BigDecimal 保持十进制语义），其余类型原样（含 null） */
    private static Object coerceValue(Object v, String type) {
        if ("CHECKBOX".equals(type)) return coerceCheckbox(v);
        if ("AMOUNT".equals(type) && v instanceof String s) {
            String trimmed = s.trim();
            if (!trimmed.isEmpty()) {
                try {
                    return new BigDecimal(trimmed).stripTrailingZeros();
                } catch (NumberFormatException e) {
                    return s;
                }
            }
        }
        return v;
    }

    /** 5 个操作符；返回 null 表示未知 op（整条规则跳过，fail-safe） */
    public static Boolean evalOp(Map<String, Object> when, Map<String, Object> data, String type) {
        if (when == null) return null;
        String op = String.valueOf(when.get("op"));
        Object actual = data.get(String.valueOf(when.get("field")));
        Object expected = when.get("value");
        switch (op) {
            case "eq":
                return canon(actual).equals(canon(expected));
            case "ne":
                return !canon(actual).equals(canon(expected));
            case "empty":
                return isEmpty(actual);
            case "notEmpty":
                return !isEmpty(actual);
            case "contains": {
                if ("CHECKBOX".equals(type) || actual instanceof List<?>) {
                    String target = canon(expected);
                    for (Object item : coerceCheckbox(actual)) {
                        if (canon(item).equals(target)) return true;
                    }
                    return false;
                }
                if ("SELECT".equals(type) || "RADIO".equals(type)) {
                    return canon(actual).equals(canon(expected));
                }
                return canon(actual).contains(canon(expected));
            }
            default:
                return null;
        }
    }

    /** 稳定指纹：严格按 fields 声明顺序拼接（禁止键序遍历） */
    private static String fingerprint(List<Map<String, Object>> fields, Map<String, Boolean> visible,
                                      Map<String, Boolean> required, Map<String, Object> data) {
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> field : fields) {
            String key = String.valueOf(field.get("key"));
            sb.append(key).append('=')
                    .append(Boolean.TRUE.equals(visible.get(key)) ? '1' : '0')
                    .append(Boolean.TRUE.equals(required.get(key)) ? '1' : '0')
                    .append(canon(data.get(key))).append(';');
        }
        return sb.toString();
    }

    /**
     * 前后端同构求值：顺序执行、后覆盖前；最多 4 轮，指纹重复或到达不动点即停。
     *
     * @param schema     归一化前的 schema Map
     * @param values     当前表单值（前端为真实表单，后端为候选数据）
     * @param allowedKeys 权限可见键集；条件字段或动作目标不在其中则跳过
     */
    public static EvaluationResult evaluate(Map<String, Object> schema, Map<String, Object> values,
                                            Set<String> allowedKeys) {
        Set<String> allowed = allowedKeys == null ? Set.of() : allowedKeys;
        List<Map<String, Object>> fields = fieldsOf(schema);
        List<Map<String, Object>> rules = rulesOf(schema);
        Map<String, Map<String, Object>> fieldByKey = new LinkedHashMap<>();
        Map<String, Boolean> visible = new LinkedHashMap<>();
        Map<String, Boolean> required = new LinkedHashMap<>();
        Map<String, Object> data = new LinkedHashMap<>();
        if (values != null) data.putAll(values);

        for (Map<String, Object> field : fields) {
            String key = String.valueOf(field.get("key"));
            fieldByKey.put(key, field);
            visible.put(key, true);
            required.put(key, Boolean.TRUE.equals(field.get("required")));
            if ("CHECKBOX".equals(fieldType(field)) && data.containsKey(key)) {
                data.put(key, coerceCheckbox(data.get(key)));
            }
        }

        Set<String> seen = new LinkedHashSet<>();
        for (int pass = 0; pass < MAX_PASSES; pass++) {
            String before = fingerprint(fields, visible, required, data);
            if (seen.contains(before)) break;
            seen.add(before);

            for (Map<String, Object> rule : rules) {
                Map<String, Object> when = mapOf(rule.get("when"));
                if (when == null) continue;
                String conditionField = String.valueOf(when.get("field"));
                if (!allowed.contains(conditionField)) continue;
                Map<String, Object> conditionDef = fieldByKey.get(conditionField);
                Boolean hit = evalOp(when, data, conditionDef == null ? "TEXT" : fieldType(conditionDef));
                if (hit == null || !hit) continue;

                for (Map<String, Object> action : actionsOf(rule.get("then"))) {
                    String target = String.valueOf(action.get("target"));
                    if (!allowed.contains(target)) continue;
                    Map<String, Object> targetField = fieldByKey.get(target);
                    if (targetField == null) continue;
                    String op = String.valueOf(action.get("action"));
                    switch (op) {
                        case "show" -> visible.put(target, true);
                        case "hide" -> visible.put(target, false);
                        case "required" -> required.put(target, true);
                        case "optional" -> required.put(target, false);
                        case "setValue" -> {
                            if (!VALUE_TYPES.contains(fieldType(targetField))) break;
                            data.put(target, coerceValue(action.get("value"), fieldType(targetField)));
                        }
                        default -> {
                            // 未知 action 忽略，不影响其它动作
                        }
                    }
                }
            }

            if (fingerprint(fields, visible, required, data).equals(before)) break;
        }

        Set<String> hidden = new LinkedHashSet<>();
        Set<String> effectiveRequired = new LinkedHashSet<>();
        Map<String, Object> virtual = new LinkedHashMap<>();
        for (Map<String, Object> field : fields) {
            String key = String.valueOf(field.get("key"));
            boolean isVisible = Boolean.TRUE.equals(visible.get(key));
            if (!isVisible) hidden.add(key);
            if (Boolean.TRUE.equals(required.get(key)) && isVisible && allowed.contains(key)) {
                effectiveRequired.add(key);
            }
            virtual.put(key, data.get(key));
        }
        return new EvaluationResult(hidden, effectiveRequired, virtual);
    }

    /**
     * 提交期必填复核：只把「有效必填 ∩ 可见 ∩ 可编辑 && 候选值为空」的字段列为缺失。
     * 隐藏字段一律豁免（优先级高于静态 required）；不可编辑字段不判（用户无法修正）。
     * 判空使用 candidate 的实际提交值，setValue 的虚拟值仅用于链式条件判定，绝不代替落库值。
     *
     * @throws BizException W_FORM_INVALID，消息带字段 label
     */
    public static void verifyRequired(Map<String, Object> schema, Map<String, Object> candidate,
                                      Set<String> visibleKeys, Set<String> editableKeys) {
        List<Map<String, Object>> fields = fieldsOf(schema);
        if (fields.isEmpty()) return;
        Set<String> visible = visibleKeys == null ? Set.of() : visibleKeys;
        Set<String> editable = editableKeys == null ? Set.of() : editableKeys;

        EvaluationResult result = evaluate(schema, candidate, visible);
        Set<String> judged = new LinkedHashSet<>(result.getEffectiveRequiredKeys());
        judged.retainAll(editable);

        List<String> missingLabels = new ArrayList<>();
        for (Map<String, Object> field : fields) {
            String key = String.valueOf(field.get("key"));
            if (!judged.contains(key)) continue;
            Object value = candidate == null ? null : candidate.get(key);
            if ("CHECKBOX".equals(fieldType(field))) value = coerceCheckbox(value);
            if (isEmpty(value)) missingLabels.add(fieldLabel(field, key));
        }
        if (!missingLabels.isEmpty()) {
            throw new BizException(ErrorCode.W_FORM_INVALID,
                    "以下字段为必填：" + String.join("、", missingLabels));
        }
    }
}
