package com.mfp.wf.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.PageResult;
import com.mfp.common.json.JsonUtil;
import com.mfp.wf.engine.FieldPermissionEvaluator;
import com.mfp.wf.engine.FieldPermissionEvaluator.UserRelation;
import com.mfp.wf.engine.FormRuleEvaluator;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.engine.model.ProcessModel.FieldPermDef;
import com.mfp.wf.entity.*;
import com.mfp.wf.kafka.WfEventPublisher;
import com.mfp.wf.mapper.FormDataMapper;
import com.mfp.wf.mapper.FormDefinitionMapper;
import com.mfp.wf.mapper.ProcessDefinitionMapper;
import com.mfp.wf.mapper.ProcessInstanceMapper;
import com.mfp.wf.mapper.SurveyTargetMapper;
import com.mfp.wf.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 问卷（FR-WF-05）：复用表单定义 + 实例 + 任务链路，定向收集填写
 */
@Service
@RequiredArgsConstructor
public class SurveyService {

    private final ProcessDefinitionMapper definitionMapper;
    private final FormDefinitionMapper formMapper;
    private final ProcessInstanceMapper instanceMapper;
    private final TaskMapper taskMapper;
    private final SurveyTargetMapper surveyTargetMapper;
    private final FormDataMapper formDataMapper;
    private final WorkflowEngine engine;
    private final WfEventPublisher publisher;

    static final String SURVEY_KEY = "SURVEY_INTERNAL";

    /** 发送问卷：按人群批量生成填写任务（内部定义 procKey=SURVEY_INTERNAL，定义列表不展示） */
    @Transactional
    public Map<String, Object> send(Long formId, String title, List<String> targets,
                                    LocalDateTime deadline, boolean anonymous, String initiator) {
        FormDefinition form = formMapper.selectById(formId);
        if (form == null || !"PUBLISHED".equals(form.getStatus())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "表单模板不存在或未发布");
        }
        if (targets == null || targets.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "发送人群不能为空");
        }

        ProcessDefinition def = new ProcessDefinition();
        def.setProcKey(SURVEY_KEY);
        def.setName("问卷：" + title);
        def.setVersion(nextSurveyVersion());
        def.setBizType("SURVEY");
        def.setContent(JsonUtil.toJson(Map.of(
                "nodes", List.of(Map.of("key", "start", "type", "START", "name", "填写"),
                        Map.of("key", "end", "type", "END", "name", "截止")),
                "flows", List.of(Map.of("from", "start", "to", "end")))));
        def.setStatus("PUBLISHED");
        def.setFormId(formId);
        def.setSurveyConfig(JsonUtil.toJson(Map.of(
                "deadline", deadline == null ? "" : deadline.toString(),
                "anonymous", anonymous)));
        def.setPublisherId(initiator);
        def.setPublishedAt(LocalDateTime.now());
        def.setCreatedBy(initiator);
        definitionMapper.insert(def);

        ProcessInstance instance = new ProcessInstance();
        instance.setId(engine.newId("PI"));
        instance.setDefinitionId(def.getId());
        instance.setBizType("SURVEY");
        instance.setTitle(title);
        instance.setInitiatorId(initiator);
        instance.setStatus("RUNNING");
        instance.setCurrentNode("start");
        instanceMapper.insert(instance);

        Set<String> distinct = new LinkedHashSet<>(targets);
        for (String empId : distinct) {
            SurveyTarget st = new SurveyTarget();
            st.setInstanceId(instance.getId());
            st.setEmpId(empId);
            st.setStatus("PENDING");
            surveyTargetMapper.insert(st);

            Task task = new Task();
            task.setId(engine.newId("TK"));
            task.setInstanceId(instance.getId());
            task.setNodeKey("start");
            task.setNodeName("问卷填写");
            task.setAssigneeId(empId);
            task.setStatus("PENDING");
            task.setButtons(JsonUtil.toJson(List.of("SUBMIT", "SAVE")));
            if (deadline != null) task.setDeadline(deadline);
            task.setUrgeCount(0);
            task.setCreatedAt(LocalDateTime.now());
            taskMapper.insert(task);

            publisher.todoCreated(task.getId(), empId, title + " · 问卷填写");
            publisher.sendMessage("survey_invite", Map.of(
                    "empId", empId, "title", title, "instanceId", instance.getId(),
                    "deadline", deadline == null ? "" : deadline.toString()));
        }
        return Map.of("instanceId", instance.getId(), "sent", distinct.size());
    }

    /** 每份问卷一个内部定义（截止时间/是否匿名挂在定义上）；proc_key + version 有唯一键，版本必须递增 */
    private int nextSurveyVersion() {
        ProcessDefinition latest = definitionMapper.selectOne(new LambdaQueryWrapper<ProcessDefinition>()
                .eq(ProcessDefinition::getProcKey, SURVEY_KEY)
                .orderByDesc(ProcessDefinition::getVersion)
                .last("LIMIT 1"));
        return latest == null || latest.getVersion() == null ? 1 : latest.getVersion() + 1;
    }

    public PageResult<Map<String, Object>> list(int pageNum, int pageSize) {
        Page<ProcessInstance> page = instanceMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<ProcessInstance>()
                        .eq(ProcessInstance::getBizType, "SURVEY")
                        .orderByDesc(ProcessInstance::getCreatedAt));
        List<Map<String, Object>> rows = page.getRecords().stream().map(this::withStats).toList();
        return PageResult.of(page.getTotal(), pageNum, pageSize, rows);
    }

    private Map<String, Object> withStats(ProcessInstance instance) {
        List<SurveyTarget> targets = surveyTargetMapper.selectList(new LambdaQueryWrapper<SurveyTarget>()
                .eq(SurveyTarget::getInstanceId, instance.getId()));
        long submitted = targets.stream().filter(t -> "SUBMITTED".equals(t.getStatus())).count();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("instance", instance);
        row.put("total", targets.size());
        row.put("submitted", submitted);
        row.put("rate", targets.isEmpty() ? 0 : Math.round(submitted * 100.0 / targets.size()));
        row.put("pending", targets.size() - submitted);
        return row;
    }

    /** 统计：提交率 + 选择题分布 + 开放意见（匿名问卷不展示填写人） */
    public Map<String, Object> statistics(String instanceId) {
        ProcessInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null) throw new BizException(ErrorCode.NOT_FOUND, "问卷不存在");
        ProcessDefinition def = definitionMapper.selectById(instance.getDefinitionId());
        List<SurveyTarget> targets = surveyTargetMapper.selectList(new LambdaQueryWrapper<SurveyTarget>()
                .eq(SurveyTarget::getInstanceId, instanceId));
        long submitted = targets.stream().filter(t -> "SUBMITTED".equals(t.getStatus())).count();
        boolean anonymous = def != null && def.getSurveyConfig() != null
                && def.getSurveyConfig().contains("\"anonymous\":true");

        List<Task> tasks = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instanceId).eq(Task::getStatus, "AGREED"));
        Map<String, Map<String, Long>> choiceStats = new LinkedHashMap<>();
        List<Map<String, Object>> openAnswers = new ArrayList<>();
        for (Task t : tasks) {
            FormData fd = t.getFormDataId() == null ? null : formDataMapper.selectById(t.getFormDataId());
            if (fd == null) continue;
            Map<String, Object> data = JsonUtil.fromJson(fd.getData(), new TypeReference<Map<String, Object>>() {
            });
            for (var e : data.entrySet()) {
                Object v = e.getValue();
                if (v instanceof List<?> list) {
                    list.forEach(x -> choiceStats
                            .computeIfAbsent(e.getKey(), k -> new LinkedHashMap<>())
                            .merge(String.valueOf(x), 1L, Long::sum));
                } else if (v != null && !String.valueOf(v).isBlank()) {
                    String s = String.valueOf(v);
                    if (s.length() > 12) {
                        Map<String, Object> ans = new LinkedHashMap<>();
                        if (!anonymous) ans.put("empId", t.getAssigneeId());
                        ans.put("field", e.getKey());
                        ans.put("answer", s);
                        openAnswers.add(ans);
                    } else {
                        choiceStats.computeIfAbsent(e.getKey(), k -> new LinkedHashMap<>())
                                .merge(s, 1L, Long::sum);
                    }
                }
            }
        }
        // 字段 key → 问题标题：页面用标题展示统计项，而不是把 key 当标题
        Map<String, String> fieldLabels = new LinkedHashMap<>();
        FormDefinition form = instance.getFormId() == null ? null : formMapper.selectById(instance.getFormId());
        if (form != null && form.getSchemaJson() != null) {
            Map<String, Object> schema = JsonUtil.fromJson(form.getSchemaJson(), new TypeReference<Map<String, Object>>() {
            });
            for (Map<String, Object> field : FormRuleEvaluator.fieldsOf(schema)) {
                String key = String.valueOf(field.get("key"));
                fieldLabels.put(key, FormRuleEvaluator.fieldLabel(field, key));
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("instance", instance);
        result.put("total", targets.size());
        result.put("submitted", submitted);
        result.put("rate", targets.isEmpty() ? 0 : Math.round(submitted * 100.0 / targets.size()));
        result.put("anonymous", anonymous);
        result.put("choiceStats", choiceStats);
        result.put("openAnswers", openAnswers);
        result.put("fieldLabels", fieldLabels);
        return result;
    }

    /** 填写提交（问卷任务完成即 target=SUBMITTED；全部提交后实例办结） */
    @Transactional
    public void submitSurvey(String taskId, Map<String, Object> data, String operatorId) {
        Task task = taskMapper.selectById(taskId);
        if (task == null || !"PENDING".equals(task.getStatus())
                || !task.getAssigneeId().equals(operatorId)) {
            throw new BizException(ErrorCode.W_TASK_NOT_FOUND, "问卷任务不存在或非本人");
        }
        ProcessInstance instance = instanceMapper.selectById(task.getInstanceId());
        if (!"RUNNING".equals(instance.getStatus())) {
            throw new BizException(ErrorCode.W_INSTANCE_FINISHED, "问卷已截止");
        }
        ProcessDefinition def = definitionMapper.selectById(instance.getDefinitionId());
        ProcessModel model = engine.parseModel(def);
        ProcessModel.NodeDef node = model.node(task.getNodeKey());

        // V1.2 补上写入过滤（evaluator 零改动）：问卷提交不能绕过字段权限
        Map<String, FieldPermDef> perms = node == null ? null : node.getFieldPerm();
        UserRelation rel = engine.relationOf(instance, operatorId);
        Map<String, Object> allowed = FieldPermissionEvaluator.filterForEdit(
                perms, data, rel, new LinkedHashSet<>());

        // 必填复核：schema 取问卷表单（实例快照版本优先）；键集由 filterForView / filterForEdit 基于 key 种子计算
        Long formId = engine.formIdOf(instance, def);
        FormDefinition form = formId == null ? null : formMapper.selectById(formId);
        Map<String, Object> schema = form == null || form.getSchemaJson() == null
                ? Map.of() : FormRuleEvaluator.parseSchema(form.getSchemaJson());
        if (!schema.isEmpty()) {
            Map<String, Object> seed = new LinkedHashMap<>();
            for (String key : FormRuleEvaluator.fieldKeys(schema)) seed.put(key, null);
            Set<String> visibleKeys = FieldPermissionEvaluator.filterForView(perms, seed, rel).keySet();
            Set<String> editableKeys = FieldPermissionEvaluator.filterForEdit(perms, seed, rel, null).keySet();
            FormRuleEvaluator.verifyRequired(schema, allowed, visibleKeys, editableKeys);
        }

        FormData fd = engine.createFormData(formId, instance.getId(), task.getId(), allowed, operatorId);
        // 回挂到任务：统计按 task.form_data_id 取答案，不挂的话问卷统计恒为空
        task.setFormDataId(fd.getId());

        task.setStatus("AGREED");
        task.setFinishedAt(LocalDateTime.now());
        task.setOpinion("问卷已提交");
        taskMapper.updateById(task);

        SurveyTarget st = surveyTargetMapper.selectOne(new LambdaQueryWrapper<SurveyTarget>()
                .eq(SurveyTarget::getInstanceId, instance.getId())
                .eq(SurveyTarget::getEmpId, operatorId));
        if (st != null) {
            st.setStatus("SUBMITTED");
            st.setSubmittedAt(LocalDateTime.now());
            surveyTargetMapper.updateById(st);
        }
        engine.writeLog(instance, "start", "问卷填写", "SUBMIT", operatorId, null, "问卷提交");

        long pending = surveyTargetMapper.selectCount(new LambdaQueryWrapper<SurveyTarget>()
                .eq(SurveyTarget::getInstanceId, instance.getId())
                .eq(SurveyTarget::getStatus, "PENDING"));
        if (pending == 0) {
            instance.setStatus("COMPLETED");
            instance.setCompletedAt(LocalDateTime.now());
            instanceMapper.updateById(instance);
        }
    }
}
