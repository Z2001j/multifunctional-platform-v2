package com.mfp.wf.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.PageResult;
import com.mfp.common.json.JsonUtil;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.service.WorkflowEngine;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.entity.FormDefinition;
import com.mfp.wf.entity.ProcessDefinition;
import com.mfp.wf.kafka.WfEventPublisher;
import com.mfp.wf.mapper.FormDefinitionMapper;
import com.mfp.wf.mapper.ProcessDefinitionMapper;
import cn.dev33.satoken.stp.StpUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 流程定义管理（FR-WF-01/02）：草稿/发布/下线/版本
 */
@Service
@RequiredArgsConstructor
public class DefinitionService {

    private final ProcessDefinitionMapper definitionMapper;
    private final FormDefinitionMapper formMapper;
    private final WorkflowEngine engine;
    private final WfEventPublisher publisher;

    public PageResult<ProcessDefinition> page(String name, String procKey, String status,
                                              String bizType, int pageNum, int pageSize) {
        LambdaQueryWrapper<ProcessDefinition> qw = new LambdaQueryWrapper<ProcessDefinition>()
                .orderByDesc(ProcessDefinition::getId);
        if (name != null && !name.isBlank()) qw.like(ProcessDefinition::getName, name);
        if (procKey != null && !procKey.isBlank()) qw.like(ProcessDefinition::getProcKey, procKey);
        if (status != null && !status.isBlank()) qw.eq(ProcessDefinition::getStatus, status);
        if (bizType != null && !bizType.isBlank()) qw.eq(ProcessDefinition::getBizType, bizType);
        // 问卷发送产生的内部定义不展示
        qw.ne(ProcessDefinition::getProcKey, "SURVEY_INTERNAL");
        Page<ProcessDefinition> page = definitionMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        return PageResult.of(page.getTotal(), pageNum, pageSize, page.getRecords());
    }

    public ProcessDefinition detail(Long id) {
        ProcessDefinition d = definitionMapper.selectById(id);
        if (d == null) throw new BizException(ErrorCode.NOT_FOUND, "流程定义不存在");
        return d;
    }

    public ProcessDefinition create(ProcessDefinition def) {
        def.setId(null);
        def.setVersion(1);
        def.setStatus("DRAFT");
        def.setCreatedBy(currentUserId());
        // 校验模型可解析
        engine.parseModel(def);
        definitionMapper.insert(def);
        return def;
    }

    /** 保存草稿（PUBLISHED 不可改 → 抛错提示另存新版本，FR-WF-02） */
    @Transactional
    public ProcessDefinition saveDraft(Long id, ProcessDefinition def) {
        ProcessDefinition old = detail(id);
        if ("PUBLISHED".equals(old.getStatus())) {
            throw new BizException(ErrorCode.W_DEF_PUBLISHED_LOCKED);
        }
        old.setName(def.getName());
        old.setBizType(def.getBizType());
        old.setFormId(def.getFormId());
        old.setSurveyConfig(def.getSurveyConfig());
        engine.parseModel(old);
        old.setContent(def.getContent());
        definitionMapper.updateById(old);
        return old;
    }

    /**
     * 绑定/升级流程定义使用的表单版本（固定版本，显式操作；不影响已发起实例，实例在发起时已快照表单版本）。
     * 只允许绑定已发布的表单版本；已发布流程定义也可通过此入口升级表单版本。
     */
    @Transactional
    public ProcessDefinition bindForm(Long id, Long formId) {
        ProcessDefinition def = detail(id);
        if (formId == null) throw new BizException(ErrorCode.PARAM_ERROR, "formId 必填");
        FormDefinition form = formMapper.selectById(formId);
        if (form == null) throw new BizException(ErrorCode.NOT_FOUND, "表单定义不存在");
        if (!"PUBLISHED".equals(form.getStatus())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "只能绑定已发布的表单版本");
        }
        def.setFormId(formId);
        definitionMapper.updateById(def);
        return def;
    }

    /** 发布：校验通过 → 版本固化（已发布版本只读） */
    @Transactional
    public ProcessDefinition publish(Long id, String operator) {
        ProcessDefinition def = detail(id);
        if (!"DRAFT".equals(def.getStatus())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "仅草稿可发布");
        }
        ProcessModel model = engine.parseModel(def);
        List<Map<String, Object>> issues = engine.validateDefinition(model);
        boolean hasError = issues.stream().anyMatch(i -> "ERROR".equals(i.get("level")));
        if (hasError) {
            throw new BizException(ErrorCode.W_DEF_INVALID,
                    "发布校验未通过：" + issues.stream()
                            .filter(i -> "ERROR".equals(i.get("level")))
                            .map(i -> String.valueOf(i.get("item")))
                            .reduce((a, b) -> a + "；" + b).orElse(""));
        }
        // 同 key 已发布版本 → 新版本号
        int maxVersion = definitionMapper.selectList(new LambdaQueryWrapper<ProcessDefinition>()
                        .eq(ProcessDefinition::getProcKey, def.getProcKey()))
                .stream().mapToInt(ProcessDefinition::getVersion).max().orElse(0);
        def.setStatus("PUBLISHED");
        def.setVersion(Math.max(def.getVersion(), maxVersion) + (maxVersion > 0 ? 1 : 0));
        def.setPublisherId(operator);
        def.setPublishedAt(LocalDateTime.now());
        definitionMapper.updateById(def);
        publisher.processEvent("DEFINITION_PUBLISHED", def.getProcKey(),
                Map.of("version", def.getVersion()));
        return def;
    }

    /** 下线：停止新实例创建；在途实例按锁定版本继续（FR-WF-02） */
    @Transactional
    public ProcessDefinition offline(Long id, String operator) {
        ProcessDefinition def = detail(id);
        if (!"PUBLISHED".equals(def.getStatus())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "仅已发布定义可下线");
        }
        def.setStatus("OFFLINE");
        definitionMapper.updateById(def);
        publisher.processEvent("DEFINITION_OFFLINE", def.getProcKey(), Map.of());
        return def;
    }

    public List<ProcessDefinition> versions(String procKey) {
        return definitionMapper.selectList(new LambdaQueryWrapper<ProcessDefinition>()
                .eq(ProcessDefinition::getProcKey, procKey)
                .orderByDesc(ProcessDefinition::getVersion));
    }

    /** 复制为新草稿 */
    @Transactional
    public ProcessDefinition copy(Long id, String operator) {
        ProcessDefinition old = detail(id);
        ProcessDefinition copy = new ProcessDefinition();
        copy.setProcKey(old.getProcKey());
        copy.setName(old.getName());
        copy.setBizType(old.getBizType());
        copy.setContent(old.getContent());
        copy.setFormId(old.getFormId());
        copy.setSurveyConfig(old.getSurveyConfig());
        int maxVersion = definitionMapper.selectList(new LambdaQueryWrapper<ProcessDefinition>()
                        .eq(ProcessDefinition::getProcKey, old.getProcKey()))
                .stream().mapToInt(ProcessDefinition::getVersion).max().orElse(0);
        copy.setVersion(maxVersion + 1);
        copy.setStatus("DRAFT");
        copy.setCreatedBy(operator);
        definitionMapper.insert(copy);
        return copy;
    }

    /** 校验（不落库，供设计器实时校验） */
    public List<Map<String, Object>> validate(String contentJson) {
        ProcessModel model = JsonUtil.fromJson(contentJson, ProcessModel.class);
        return engine.validateDefinition(model);
    }

    private String currentUserId() {
        try {
            return StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "system";
        }
    }
}
