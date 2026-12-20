package com.mfp.wf.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.json.JsonUtil;
import com.mfp.wf.engine.FormRuleEvaluator;
import com.mfp.wf.entity.FormData;
import com.mfp.wf.entity.FormDefinition;
import com.mfp.wf.entity.ProcessDefinition;
import com.mfp.wf.entity.ProcessInstance;
import com.mfp.wf.mapper.FormDataMapper;
import com.mfp.wf.mapper.FormDefinitionMapper;
import com.mfp.wf.mapper.ProcessDefinitionMapper;
import com.mfp.wf.mapper.ProcessInstanceMapper;
import cn.dev33.satoken.stp.StpUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 表单定义管理（FR-WF-06 / V1.2 schema 宽松校验）
 */
@Service
@RequiredArgsConstructor
public class FormService {

    private final FormDefinitionMapper formMapper;
    private final ProcessDefinitionMapper definitionMapper;
    private final ProcessInstanceMapper instanceMapper;
    private final FormDataMapper formDataMapper;

    public List<FormDefinition> list() {
        return formMapper.selectList(new LambdaQueryWrapper<FormDefinition>()
                .orderByDesc(FormDefinition::getId));
    }

    /** 表单总览：按 formKey 聚合（最新版本、已发布版本、版本数、引用它的流程定义） */
    public List<Map<String, Object>> overview() {
        List<FormDefinition> all = formMapper.selectList(new LambdaQueryWrapper<FormDefinition>()
                .orderByAsc(FormDefinition::getFormKey)
                .orderByDesc(FormDefinition::getVersion));
        Map<String, List<FormDefinition>> grouped = new LinkedHashMap<>();
        for (FormDefinition f : all) {
            grouped.computeIfAbsent(f.getFormKey(), k -> new ArrayList<>()).add(f);
        }
        Map<Long, FormDefinition> formById = all.stream()
                .collect(Collectors.toMap(FormDefinition::getId, f -> f, (a, b) -> a));
        List<ProcessDefinition> defs = definitionMapper.selectList(new LambdaQueryWrapper<ProcessDefinition>()
                .isNotNull(ProcessDefinition::getFormId)
                .ne(ProcessDefinition::getProcKey, "SURVEY_INTERNAL"));

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<String, List<FormDefinition>> e : grouped.entrySet()) {
            List<FormDefinition> versions = e.getValue();
            FormDefinition latest = versions.get(0);
            FormDefinition published = versions.stream()
                    .filter(v -> "PUBLISHED".equals(v.getStatus()))
                    .max(Comparator.comparing(FormDefinition::getVersion)).orElse(null);
            Set<Long> ids = versions.stream().map(FormDefinition::getId).collect(Collectors.toSet());

            List<Map<String, Object>> usages = new ArrayList<>();
            for (ProcessDefinition d : defs) {
                if (d.getFormId() == null || !ids.contains(d.getFormId())) continue;
                FormDefinition bound = formById.get(d.getFormId());
                Map<String, Object> u = new LinkedHashMap<>();
                u.put("definitionId", d.getId());
                u.put("procKey", d.getProcKey());
                u.put("name", d.getName());
                u.put("defVersion", d.getVersion());
                u.put("defStatus", d.getStatus());
                u.put("formId", d.getFormId());
                u.put("formVersion", bound == null ? null : bound.getVersion());
                u.put("upgradable", published != null && !Objects.equals(d.getFormId(), published.getId()));
                usages.add(u);
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("formKey", e.getKey());
            row.put("name", latest.getName());
            row.put("latestId", latest.getId());
            row.put("latestVersion", latest.getVersion());
            row.put("latestStatus", latest.getStatus());
            row.put("latestCreatedAt", latest.getCreatedAt());
            row.put("publishedId", published == null ? null : published.getId());
            row.put("publishedVersion", published == null ? null : published.getVersion());
            row.put("versionCount", versions.size());
            row.put("usages", usages);
            rows.add(row);
        }
        return rows;
    }

    /** 某个 formKey 的全部版本（按版本号倒序） */
    public List<FormDefinition> versions(String formKey) {
        return formMapper.selectList(new LambdaQueryWrapper<FormDefinition>()
                .eq(FormDefinition::getFormKey, formKey)
                .orderByDesc(FormDefinition::getVersion));
    }

    /** 基于指定版本创建新的草稿版本（版本号 = 当前最大版本 + 1） */
    @Transactional
    public FormDefinition copyVersion(Long id) {
        FormDefinition src = detail(id);
        int maxVersion = formMapper.selectList(new LambdaQueryWrapper<FormDefinition>()
                        .eq(FormDefinition::getFormKey, src.getFormKey()))
                .stream().mapToInt(FormDefinition::getVersion).max().orElse(0);
        FormDefinition copy = new FormDefinition();
        copy.setFormKey(src.getFormKey());
        copy.setName(src.getName());
        copy.setVersion(maxVersion + 1);
        copy.setSchemaJson(src.getSchemaJson());
        copy.setStatus("DRAFT");
        copy.setCreatorId(currentUserId());
        formMapper.insert(copy);
        return copy;
    }

    public FormDefinition detail(Long id) {
        FormDefinition f = formMapper.selectById(id);
        if (f == null) throw new BizException(ErrorCode.NOT_FOUND, "表单定义不存在");
        return f;
    }

    public FormDefinition byKey(String formKey) {
        return formMapper.selectOne(new LambdaQueryWrapper<FormDefinition>()
                .eq(FormDefinition::getFormKey, formKey)
                .orderByDesc(FormDefinition::getVersion)
                .last("LIMIT 1"));
    }

    /**
     * 宽松校验：保留原有 fields + key 校验，追加 layout / type / options / span / rules 校验。
     * 旧 schema（无 layout/rules/span/defaultValue）100% 通过；未知属性一律忽略。
     * 常量全部引用 FormRuleEvaluator，避免两份语义定义。
     */
    @SuppressWarnings("unchecked")
    public void validateSchema(String schemaJson) {
        Map<String, Object> schema = JsonUtil.fromJson(schemaJson, Map.class);
        if (schema == null) throw new BizException(ErrorCode.W_FORM_INVALID, "schema 不能为空");
        Object fieldsObj = schema.get("fields");
        if (!(fieldsObj instanceof List<?> fields)) {
            throw new BizException(ErrorCode.W_FORM_INVALID, "schema 缺少 fields 数组");
        }

        // ── 字段：key 非空 + 不重复 + 类型合法 ──
        Set<String> keys = new LinkedHashSet<>();
        Map<String, String> keyTypes = new LinkedHashMap<>();
        for (Object item : fields) {
            Map<String, Object> field = item instanceof Map<?, ?>
                    ? (Map<String, Object>) item : null;
            if (field == null) throw new BizException(ErrorCode.W_FORM_INVALID, "字段定义必须是对象");
            Object keyObj = field.get("key");
            if (keyObj == null || String.valueOf(keyObj).isBlank()) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "存在未设置标识(key)的字段");
            }
            String key = String.valueOf(keyObj);
            if (!keys.add(key)) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "字段标识 key 重复：" + key);
            }

            String type = field.get("type") == null ? "TEXT" : String.valueOf(field.get("type"));
            if (!FormRuleEvaluator.TYPES.contains(type)) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "字段 " + key + " 的控件类型不受支持");
            }
            keyTypes.put(key, type);

            // SELECT / RADIO / CHECKBOX：options 非空字符串数组且无重复
            if (FormRuleEvaluator.OPTION_TYPES.contains(type)) {
                Object options = field.get("options");
                if (!(options instanceof List<?> optionList) || optionList.isEmpty()) {
                    throw new BizException(ErrorCode.W_FORM_INVALID, "字段 " + key + " 的选项不能为空");
                }
                Set<String> distinct = new LinkedHashSet<>();
                for (Object option : optionList) {
                    if (!(option instanceof String) || String.valueOf(option).isBlank()) {
                        throw new BizException(ErrorCode.W_FORM_INVALID, "字段 " + key + " 的选项不能为空字符串");
                    }
                    if (!distinct.add(String.valueOf(option))) {
                        throw new BizException(ErrorCode.W_FORM_INVALID, "字段 " + key + " 的选项存在重复");
                    }
                }
            }

            // CHECKBOX 默认值必须是数组
            if ("CHECKBOX".equals(type) && field.get("defaultValue") != null
                    && !(field.get("defaultValue") instanceof List<?>)) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "字段 " + key + " 的默认值必须是数组");
            }

            Object span = field.get("span");
            if (span != null && !"auto".equals(span) && !"full".equals(span)) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "字段 " + key + " 的 span 只能为 auto 或 full");
            }
        }

        // ── 布局：layout 必须是对象；columns 为 1~4 的整数 ──
        Object layoutObj = schema.get("layout");
        if (layoutObj != null && !(layoutObj instanceof Map<?, ?>)) {
            throw new BizException(ErrorCode.W_FORM_INVALID, "layout 必须为对象");
        }
        if (layoutObj instanceof Map<?, ?> layout) {
            Object columns = layout.get("columns");
            if (columns != null) {
                if (!(columns instanceof Number number)
                        || number.doubleValue() != number.intValue()
                        || number.intValue() < 1 || number.intValue() > 4) {
                    throw new BizException(ErrorCode.W_FORM_INVALID, "layout.columns 必须为 1~4 的整数");
                }
            }
        }

        // ── 规则：结构合法、引用存在、枚举合法、类型匹配 ──
        Object rulesObj = schema.get("rules");
        if (rulesObj == null) return;
        if (!(rulesObj instanceof List<?> rules)) {
            throw new BizException(ErrorCode.W_FORM_INVALID, "rules 必须为数组");
        }
        Set<String> ruleIds = new LinkedHashSet<>();
        for (int i = 0; i < rules.size(); i++) {
            int no = i + 1;
            Object ruleObj = rules.get(i);
            if (!(ruleObj instanceof Map<?, ?>)) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "规则 #" + no + " 格式非法");
            }
            Map<String, Object> rule = (Map<String, Object>) ruleObj;
            Object id = rule.get("id");
            if (id != null && !ruleIds.add(String.valueOf(id))) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "规则 id 重复：" + id);
            }

            Map<String, Object> when = rule.get("when") instanceof Map<?, ?>
                    ? (Map<String, Object>) rule.get("when") : null;
            if (when == null) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "规则 #" + no + " 缺少 when 条件");
            }
            String whenField = when.get("field") == null ? "" : String.valueOf(when.get("field"));
            if (!keys.contains(whenField)) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "规则 #" + no + " 引用了不存在的字段 " + whenField);
            }
            String op = when.get("op") == null ? "" : String.valueOf(when.get("op"));
            if (!FormRuleEvaluator.OPS.contains(op)) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "规则 #" + no + " 的操作符非法");
            }
            if ("contains".equals(op) && !FormRuleEvaluator.CONTAINS_TYPES.contains(keyTypes.get(whenField))) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "规则 #" + no + " 的 contains 不支持该字段类型");
            }

            Object thenObj = rule.get("then");
            if (!(thenObj instanceof List<?> actions) || actions.isEmpty()) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "规则 #" + no + " 的 then 不能为空");
            }
            for (Object actionObj : actions) {
                if (!(actionObj instanceof Map<?, ?>)) {
                    throw new BizException(ErrorCode.W_FORM_INVALID, "规则 #" + no + " 的动作格式非法");
                }
                Map<String, Object> action = (Map<String, Object>) actionObj;
                String target = action.get("target") == null ? "" : String.valueOf(action.get("target"));
                if (!keys.contains(target)) {
                    throw new BizException(ErrorCode.W_FORM_INVALID, "规则 #" + no + " 引用了不存在的字段 " + target);
                }
                String actionName = action.get("action") == null ? "" : String.valueOf(action.get("action"));
                if (!FormRuleEvaluator.ACTIONS.contains(actionName)) {
                    throw new BizException(ErrorCode.W_FORM_INVALID, "规则 #" + no + " 的动作非法");
                }
                if ("setValue".equals(actionName)) {
                    String targetType = keyTypes.get(target);
                    if (!FormRuleEvaluator.VALUE_TYPES.contains(targetType)) {
                        throw new BizException(ErrorCode.W_FORM_INVALID,
                                "规则 #" + no + " 的 setValue 不支持字段 " + target + " 的类型");
                    }
                    if ("CHECKBOX".equals(targetType) && !(action.get("value") instanceof List<?>)) {
                        throw new BizException(ErrorCode.W_FORM_INVALID,
                                "规则 #" + no + " 的 CHECKBOX setValue 值必须是数组");
                    }
                }
            }
        }
    }

    public FormDefinition create(FormDefinition form) {
        form.setId(null);
        form.setVersion(1);
        form.setStatus("DRAFT");
        form.setCreatorId(currentUserId());
        validateSchema(form.getSchemaJson());
        formMapper.insert(form);
        return form;
    }

    @Transactional
    public FormDefinition save(Long id, FormDefinition form) {
        FormDefinition old = detail(id);
        if ("PUBLISHED".equals(old.getStatus())) {
            // 另存新版本
            FormDefinition v2 = new FormDefinition();
            v2.setFormKey(old.getFormKey());
            v2.setName(old.getName());
            v2.setVersion(old.getVersion() + 1);
            v2.setSchemaJson(form.getSchemaJson());
            v2.setStatus("DRAFT");
            v2.setCreatorId(currentUserId());
            validateSchema(v2.getSchemaJson());
            formMapper.insert(v2);
            return v2;
        }
        old.setName(form.getName());
        old.setSchemaJson(form.getSchemaJson());
        validateSchema(old.getSchemaJson());
        formMapper.updateById(old);
        return old;
    }

    @Transactional
    public FormDefinition publish(Long id, String operator) {
        FormDefinition f = detail(id);
        if (!"DRAFT".equals(f.getStatus())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "仅草稿可发布");
        }
        validateSchema(f.getSchemaJson());
        f.setStatus("PUBLISHED");
        formMapper.updateById(f);
        return f;
    }

    /**
     * 删除单个表单版本。
     * 引用保护：被流程定义绑定、被流程实例快照使用、已有表单数据时拒绝删除。
     */
    @Transactional
    public void delete(Long id) {
        detail(id); // 不存在则抛 NOT_FOUND
        assertNotReferenced(id);
        formMapper.deleteById(id);
    }

    /**
     * 删除整个表单（同一 formKey 的所有版本）。
     * 任一版本被引用则整体拒绝，避免留下悬空绑定。
     */
    @Transactional
    public void deleteGroup(String formKey) {
        List<FormDefinition> versions = versions(formKey);
        if (versions.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "表单不存在：" + formKey);
        }
        for (FormDefinition f : versions) {
            assertNotReferenced(f.getId());
        }
        formMapper.delete(new LambdaQueryWrapper<FormDefinition>()
                .eq(FormDefinition::getFormKey, formKey));
    }

    private void assertNotReferenced(Long formId) {
        List<ProcessDefinition> bound = definitionMapper.selectList(
                new LambdaQueryWrapper<ProcessDefinition>().eq(ProcessDefinition::getFormId, formId));
        if (!bound.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_ERROR,
                    "该表单版本已被流程「" + bound.get(0).getName() + "」绑定，请先升级或解除绑定");
        }
        Long instances = instanceMapper.selectCount(
                new LambdaQueryWrapper<ProcessInstance>().eq(ProcessInstance::getFormId, formId));
        if (instances != null && instances > 0) {
            throw new BizException(ErrorCode.PARAM_ERROR,
                    "该表单版本已被 " + instances + " 个流程实例使用，不可删除");
        }
        Long dataCount = formDataMapper.selectCount(
                new LambdaQueryWrapper<FormData>().eq(FormData::getFormId, formId));
        if (dataCount != null && dataCount > 0) {
            throw new BizException(ErrorCode.PARAM_ERROR,
                    "该表单版本已有 " + dataCount + " 条表单数据，不可删除");
        }
    }

    private String currentUserId() {
        try {
            return StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "system";
        }
    }
}
