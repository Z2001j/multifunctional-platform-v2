package com.mfp.wf.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.json.JsonUtil;
import com.mfp.wf.entity.FormDefinition;
import com.mfp.wf.mapper.FormDefinitionMapper;
import cn.dev33.satoken.stp.StpUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 表单定义管理（FR-WF-06）
 */
@Service
@RequiredArgsConstructor
public class FormService {

    private final FormDefinitionMapper formMapper;

    public List<FormDefinition> list() {
        return formMapper.selectList(new LambdaQueryWrapper<FormDefinition>()
                .orderByDesc(FormDefinition::getId));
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

    @SuppressWarnings("unchecked")
    public void validateSchema(String schemaJson) {
        Map<String, Object> schema = JsonUtil.fromJson(schemaJson, Map.class);
        Object fields = schema.get("fields");
        if (!(fields instanceof List<?> list)) {
            throw new BizException(ErrorCode.W_FORM_INVALID, "schema 缺少 fields 数组");
        }
        for (Object o : list) {
            Map<String, Object> field = (Map<String, Object>) o;
            if (field.get("key") == null || String.valueOf(field.get("key")).isBlank()) {
                throw new BizException(ErrorCode.W_FORM_INVALID, "存在未设置标识(key)的字段");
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

    private String currentUserId() {
        try {
            return StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "system";
        }
    }
}
