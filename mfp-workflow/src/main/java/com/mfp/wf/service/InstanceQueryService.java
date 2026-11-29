package com.mfp.wf.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.PageResult;
import com.mfp.common.json.JsonUtil;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.entity.*;
import com.mfp.wf.mapper.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 实例/任务查询与详情装配（FR-RUN）：
 * 待办/已办/我发起的/抄送我的、实例详情（流程级+字段级权限裁剪）、任务处理页数据
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InstanceQueryService {

    private final ProcessInstanceMapper instanceMapper;
    private final TaskMapper taskMapper;
    private final InstanceLogMapper logMapper;
    private final FormDataMapper formDataMapper;
    private final ProcessDefinitionMapper definitionMapper;
    private final SurveyTargetMapper surveyTargetMapper;
    private final FormDefinitionMapper formMapper;
    private final WorkflowEngine engine;

    // ────────────── 列表 ──────────────
    public PageResult<Task> todo(String empId, int pageNum, int pageSize) {
        return taskPage(new LambdaQueryWrapper<Task>()
                .eq(Task::getAssigneeId, empId)
                .eq(Task::getStatus, "PENDING")
                .orderByDesc(Task::getCreatedAt), pageNum, pageSize);
    }

    public PageResult<Task> done(String empId, int pageNum, int pageSize) {
        return taskPage(new LambdaQueryWrapper<Task>()
                .eq(Task::getAssigneeId, empId)
                .in(Task::getStatus, "AGREED", "REJECTED", "TRANSFERRED")
                .orderByDesc(Task::getFinishedAt), pageNum, pageSize);
    }

    public PageResult<ProcessInstance> initiated(String empId, int pageNum, int pageSize) {
        Page<ProcessInstance> page = instanceMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<ProcessInstance>()
                        .eq(ProcessInstance::getInitiatorId, empId)
                        .orderByDesc(ProcessInstance::getCreatedAt));
        return PageResult.of(page.getTotal(), pageNum, pageSize, page.getRecords());
    }

    public PageResult<ProcessInstance> cc(String empId, int pageNum, int pageSize) {
        List<String> instanceIds = logMapper.selectList(new LambdaQueryWrapper<InstanceLog>()
                        .eq(InstanceLog::getAction, "CC")
                        .eq(InstanceLog::getTargetId, empId)
                        .orderByDesc(InstanceLog::getId))
                .stream().map(InstanceLog::getInstanceId).distinct().toList();
        Page<ProcessInstance> page = instanceMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<ProcessInstance>()
                        .in(!instanceIds.isEmpty(), ProcessInstance::getId, instanceIds.isEmpty() ? List.of("none") : instanceIds)
                        .orderByDesc(ProcessInstance::getCreatedAt));
        return PageResult.of(page.getTotal(), pageNum, pageSize, page.getRecords());
    }

    /** 管理员全量实例监控（FR-WF-02 列表） */
    public PageResult<ProcessInstance> allInstances(String title, String status, String bizType,
                                                    int pageNum, int pageSize) {
        LambdaQueryWrapper<ProcessInstance> qw = new LambdaQueryWrapper<ProcessInstance>()
                .orderByDesc(ProcessInstance::getCreatedAt);
        if (title != null && !title.isBlank()) qw.like(ProcessInstance::getTitle, title);
        if (status != null && !status.isBlank()) qw.eq(ProcessInstance::getStatus, status);
        if (bizType != null && !bizType.isBlank()) qw.eq(ProcessInstance::getBizType, bizType);
        Page<ProcessInstance> page = instanceMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        return PageResult.of(page.getTotal(), pageNum, pageSize, page.getRecords());
    }

    private PageResult<Task> taskPage(LambdaQueryWrapper<Task> qw, int pageNum, int pageSize) {
        Page<Task> page = taskMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        return PageResult.of(page.getTotal(), pageNum, pageSize, page.getRecords());
    }

    // ────────────── 实例详情（流程级权限 + 字段级裁剪） ──────────────
    public Map<String, Object> instanceDetail(String instanceId, String viewerId) {
        ProcessInstance instance = requireInstance(instanceId);
        engine.checkInstanceVisible(instance, viewerId);   // 流程级权限（后端强制）
        ProcessDefinition def = definitionMapper.selectById(instance.getDefinitionId());
        ProcessModel model = engine.parseModel(def);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("instance", instance);
        result.put("definition", Map.of("name", def.getName(), "procKey", def.getProcKey(),
                "version", def.getVersion(), "bizType", def.getBizType()));

        // 表单数据：按查看者与实例的关系做字段裁剪（未授权字段不出现在响应中）
        Map<String, Object> data = engine.currentData(instance);
        Map<String, Object> filtered = engine.viewData(instance, model.node(instance.getCurrentNode()), data, viewerId);
        result.put("formData", filtered);
        if (def.getFormId() != null) {
            result.put("formSchema", formSchemaOf(def.getFormId()));
        }

        // 任务与轨迹
        List<Task> tasks = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instanceId).orderByAsc(Task::getCreatedAt));
        result.put("tasks", tasks);
        result.put("trace", logMapper.selectList(new LambdaQueryWrapper<InstanceLog>()
                .eq(InstanceLog::getInstanceId, instanceId).orderByAsc(InstanceLog::getId)));
        return result;
    }

    /** 任务处理页数据：schema + 已裁剪数据 + 可用按钮 + 轨迹（FR-RUN-05） */
    public Map<String, Object> taskDetail(String taskId, String viewerId) {
        Task task = taskMapper.selectById(taskId);
        if (task == null) throw new BizException(ErrorCode.W_TASK_NOT_FOUND);
        ProcessInstance instance = requireInstance(task.getInstanceId());
        engine.checkInstanceVisible(instance, viewerId);
        ProcessDefinition def = definitionMapper.selectById(instance.getDefinitionId());
        ProcessModel model = engine.parseModel(def);
        ProcessModel.NodeDef node = model.node(task.getNodeKey());

        if (!"PENDING".equals(task.getStatus()) && !viewerId.equals(task.getAssigneeId())) {
            // 非待办任务仅处理人与管理员可见数据
            var roles = engine.relationOf(instance, viewerId);
            if (!roles.currentAssignee() && !roles.historicalAssignee()
                    && !roles.initiator() && !viewerRoles(viewerId).contains("WF_ADMIN")) {
                throw new BizException(ErrorCode.A_NO_PERMISSION, "无权查看该任务");
            }
        } else if ("PENDING".equals(task.getStatus()) && !viewerId.equals(task.getAssigneeId())) {
            throw new BizException(ErrorCode.W_TASK_NOT_FOUND, "任务不存在或非当前处理人");
        }

        Map<String, Object> data = engine.currentData(instance);
        Map<String, Object> filtered = engine.viewData(instance, node, data, viewerId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("task", task);
        result.put("instance", instance);
        result.put("definition", Map.of("name", def.getName(), "version", def.getVersion()));
        result.put("formSchema", node != null && node.getFormKey() != null
                ? formSchemaByKey(node.getFormKey()) : formSchemaOf(def.getFormId()));
        result.put("formData", filtered);
        result.put("trace", logMapper.selectList(new LambdaQueryWrapper<InstanceLog>()
                .eq(InstanceLog::getInstanceId, instance.getId()).orderByAsc(InstanceLog::getId)));
        return result;
    }

    /** 按主表单 ID 返回 schema */
    @SuppressWarnings("unchecked")
    private Map<String, Object> formSchemaOf(Long formId) {
        if (formId == null) return Map.of();
        FormDefinition f = formMapper.selectById(formId);
        return f == null ? Map.of() : JsonUtil.fromJson(f.getSchemaJson(), Map.class);
    }

    /** 按表单 key 取最新版 schema（节点绑定表单） */
    @SuppressWarnings("unchecked")
    Map<String, Object> formSchemaByKey(String formKey) {
        FormDefinition f = formMapper.selectOne(new LambdaQueryWrapper<FormDefinition>()
                .eq(FormDefinition::getFormKey, formKey)
                .orderByDesc(FormDefinition::getVersion)
                .last("LIMIT 1"));
        return f == null ? Map.of() : JsonUtil.fromJson(f.getSchemaJson(), Map.class);
    }

    private List<String> viewerRoles(String viewerId) {
        try {
            return cn.dev33.satoken.stp.StpUtil.getRoleList(viewerId);
        } catch (Exception e) {
            return List.of();
        }
    }

    private ProcessInstance requireInstance(String instanceId) {
        ProcessInstance i = instanceMapper.selectById(instanceId);
        if (i == null) throw new BizException(ErrorCode.NOT_FOUND, "流程实例不存在");
        return i;
    }
}
