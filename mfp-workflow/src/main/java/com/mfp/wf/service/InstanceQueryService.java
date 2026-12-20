package com.mfp.wf.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.PageResult;
import com.mfp.common.json.JsonUtil;
import com.mfp.api.dto.EmployeeDTO;
import com.mfp.api.feign.OrgClient;
import com.mfp.wf.engine.FieldPermissionEvaluator;
import com.mfp.wf.engine.FieldPermissionEvaluator.UserRelation;
import com.mfp.wf.engine.FormRuleEvaluator;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.engine.model.ProcessModel.FieldPermDef;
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
    private final ProcessAttachmentMapper attachmentMapper;
    private final WfFileMapper fileMapper;
    private final OrgClient orgClient;

    // ────────────── 列表 ──────────────
    public PageResult<Task> todo(String empId, int pageNum, int pageSize) {
        return enrichTasks(taskPage(new LambdaQueryWrapper<Task>()
                .eq(Task::getAssigneeId, empId)
                .eq(Task::getStatus, "PENDING")
                .orderByDesc(Task::getCreatedAt), pageNum, pageSize));
    }

    public PageResult<Task> done(String empId, int pageNum, int pageSize) {
        PageResult<Task> page = enrichTasks(taskPage(new LambdaQueryWrapper<Task>()
                .eq(Task::getAssigneeId, empId)
                .in(Task::getStatus, "AGREED", "REJECTED", "TRANSFERRED")
                .orderByDesc(Task::getFinishedAt), pageNum, pageSize));
        markActions(page.getList());
        return page;
    }

    /**
     * 已办动作：任务状态只有 AGREED/REJECTED/TRANSFERRED，「退回」与「驳回」同为 REJECTED，
     * 用同一人同一节点、完成时刻附近的轨迹记录（RETURN/REJECT/TRANSFER）区分，供「我的动作」列展示。
     */
    private void markActions(List<Task> rows) {
        List<String> instanceIds = rows.stream().map(Task::getInstanceId).filter(Objects::nonNull).distinct().toList();
        if (instanceIds.isEmpty()) return;
        List<InstanceLog> logs = logMapper.selectList(new LambdaQueryWrapper<InstanceLog>()
                .in(InstanceLog::getInstanceId, instanceIds)
                .in(InstanceLog::getAction, "RETURN", "REJECT", "TRANSFER"));
        for (Task task : rows) {
            if (task.getFinishedAt() == null) continue;
            InstanceLog best = null;
            long bestDiff = Long.MAX_VALUE;
            for (InstanceLog log : logs) {
                if (log.getCreatedAt() == null
                        || !Objects.equals(log.getInstanceId(), task.getInstanceId())
                        || !Objects.equals(log.getNodeKey(), task.getNodeKey())
                        || !Objects.equals(log.getOperatorId(), task.getAssigneeId())) continue;
                long diff = Math.abs(java.time.Duration.between(log.getCreatedAt(), task.getFinishedAt()).toMillis());
                if (diff <= 5000 && diff < bestDiff) {
                    best = log;
                    bestDiff = diff;
                }
            }
            if (best != null) {
                task.setAction(best.getAction());
            }
        }
    }

    public PageResult<ProcessInstance> initiated(String empId, int pageNum, int pageSize) {
        Page<ProcessInstance> page = instanceMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<ProcessInstance>()
                        .eq(ProcessInstance::getInitiatorId, empId)
                        .orderByDesc(ProcessInstance::getCreatedAt));
        return enrichInstances(PageResult.of(page.getTotal(), pageNum, pageSize, page.getRecords()));
    }

    public PageResult<ProcessInstance> cc(String empId, int pageNum, int pageSize) {
        List<String> instanceIds = logMapper.selectList(new LambdaQueryWrapper<InstanceLog>()
                        .eq(InstanceLog::getAction, "CC")
                        .eq(InstanceLog::getTargetId, empId)
                        .orderByDesc(InstanceLog::getId))
                .stream().map(InstanceLog::getInstanceId).distinct().toList();
        // 没有抄送记录就直接返回空页：下面的 in 条件不能在空集合时省略，否则等于查全表
        if (instanceIds.isEmpty()) {
            return PageResult.of(0, pageNum, pageSize, List.of());
        }
        Page<ProcessInstance> page = instanceMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<ProcessInstance>()
                        .in(ProcessInstance::getId, instanceIds)
                        .orderByDesc(ProcessInstance::getCreatedAt));
        return enrichInstances(PageResult.of(page.getTotal(), pageNum, pageSize, page.getRecords()));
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
        return enrichInstances(PageResult.of(page.getTotal(), pageNum, pageSize, page.getRecords()));
    }

    /** 待办/已办行补流程标题与发起人姓名（一次批量查实例 + 一次批量查姓名） */
    private PageResult<Task> enrichTasks(PageResult<Task> page) {
        List<String> instanceIds = page.getList().stream().map(Task::getInstanceId)
                .filter(Objects::nonNull).distinct().toList();
        if (instanceIds.isEmpty()) return page;
        Map<String, ProcessInstance> instances = new HashMap<>();
        for (ProcessInstance i : instanceMapper.selectBatchIds(instanceIds)) {
            instances.put(i.getId(), i);
        }
        Map<String, String> names = namesOf(instances.values().stream()
                .map(ProcessInstance::getInitiatorId).toList());
        for (Task task : page.getList()) {
            ProcessInstance instance = instances.get(task.getInstanceId());
            if (instance == null) continue;
            task.setInstanceTitle(instance.getTitle());
            task.setInitiatorName(displayName(names, instance.getInitiatorId()));
        }
        return page;
    }

    /** 实例行补发起人姓名与当前节点名（节点名按定义版本解析，同一定义只解析一次） */
    private PageResult<ProcessInstance> enrichInstances(PageResult<ProcessInstance> page) {
        Map<String, String> names = namesOf(page.getList().stream()
                .map(ProcessInstance::getInitiatorId).toList());
        Map<Long, ProcessModel> models = new HashMap<>();
        for (ProcessInstance instance : page.getList()) {
            instance.setInitiatorName(displayName(names, instance.getInitiatorId()));
            if (instance.getCurrentNode() != null) {
                instance.setCurrentNodeName(nodeNameOf(modelOf(instance.getDefinitionId(), models),
                        instance.getCurrentNode()));
            }
        }
        return page;
    }

    private ProcessModel modelOf(Long definitionId, Map<Long, ProcessModel> cache) {
        if (definitionId == null) return null;
        ProcessModel cached = cache.get(definitionId);
        if (cached != null) return cached;
        ProcessDefinition def = definitionMapper.selectById(definitionId);
        if (def == null) return null;
        ProcessModel model = engine.parseModel(def);
        cache.put(definitionId, model);
        return model;
    }

    /** 批量取姓名；org 不可用时返回空映射，调用方回退显示平台人员 ID */
    private Map<String, String> namesOf(List<String> empIds) {
        List<String> ids = empIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return Map.of();
        try {
            var resp = orgClient.batchEmployees(ids);
            if (resp == null || !resp.isSuccess() || resp.getData() == null) return Map.of();
            Map<String, String> names = new HashMap<>();
            for (EmployeeDTO e : resp.getData()) {
                if (e.getEmpId() != null && e.getName() != null) names.put(e.getEmpId(), e.getName());
            }
            return names;
        } catch (Exception e) {
            log.debug("批量查询人员姓名失败，列表回退显示平台 ID: {}", e.getMessage());
            return Map.of();
        }
    }

    private String displayName(Map<String, String> names, String empId) {
        String name = empId == null ? null : names.get(empId);
        return name == null || name.isBlank() ? empId : name;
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
        // V1.2：额外补齐「可见但无值」字段的 null，前端 visibleKeys 才能精确等于服务端裁剪结果
        Map<String, Object> data = engine.currentData(instance);
        Long formId = engine.formIdOf(instance, def);
        Map<String, Object> schemaMap = formSchemaOf(formId);
        Map<String, Object> filtered = viewDataWithKeys(
                instance, model.node(instance.getCurrentNode()), data, viewerId, schemaMap);
        result.put("formData", filtered);
        if (formId != null) {
            result.put("formSchema", schemaMap);
        }

        // 任务与轨迹
        List<Task> tasks = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instanceId).orderByAsc(Task::getCreatedAt));
        result.put("tasks", tasks);
        List<InstanceLog> trace = logMapper.selectList(new LambdaQueryWrapper<InstanceLog>()
                .eq(InstanceLog::getInstanceId, instanceId).orderByAsc(InstanceLog::getId));
        result.put("trace", trace);

        // 层级节点导航：按 parentKey 构树，内接子流程挂到触发节点下
        result.put("nodeTree", buildNodeTree(instance, model, tasks, trace, viewerId));

        // 流程基础信息补充：当前处理人 + 申请人姓名（org 不可用时兜底 initiatorId）
        result.put("currentHandler", currentHandler(tasks, instance));
        result.put("applicantName", applicantName(instance.getInitiatorId()));

        // 流程附件列表（按节点+字段的引用，倒序；受字段级权限约束）
        result.put("attachments", attachmentsOf(instance, viewerId, model, schemaMap));
        // 节点记录：按 nodeKey 分组，组内 tasks+trace 合并按时间倒序（最新在上）
        result.put("nodeRecords", nodeRecords(tasks, trace));
        return result;
    }

    /**
     * 节点记录：nodeKey → 该节点的记录数组（tasks + trace 合并，按时间倒序，最新在最上）。
     * 每条记录带 type(TASK/LOG) 便于前端区分；序号由前端按下标生成。
     */
    private Map<String, List<Map<String, Object>>> nodeRecords(List<Task> tasks, List<InstanceLog> trace) {
        Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (InstanceLog log : trace) {
            String nodeKey = log.getNodeKey() == null ? "" : log.getNodeKey();
            Map<String, Object> vo = new LinkedHashMap<>();
            vo.put("type", "LOG");
            vo.put("id", log.getId());
            vo.put("nodeKey", log.getNodeKey());
            vo.put("nodeName", log.getNodeName());
            vo.put("action", log.getAction());
            vo.put("operatorId", log.getOperatorId());
            vo.put("targetId", log.getTargetId());
            vo.put("opinion", log.getOpinion());
            vo.put("createdAt", log.getCreatedAt());
            grouped.computeIfAbsent(nodeKey, k -> new ArrayList<>()).add(vo);
        }
        for (Task task : tasks) {
            String nodeKey = task.getNodeKey() == null ? "" : task.getNodeKey();
            Map<String, Object> vo = new LinkedHashMap<>();
            vo.put("type", "TASK");
            vo.put("id", task.getId());
            vo.put("nodeKey", task.getNodeKey());
            vo.put("nodeName", task.getNodeName());
            vo.put("status", task.getStatus());
            vo.put("assigneeId", task.getAssigneeId());
            vo.put("opinion", task.getOpinion());
            vo.put("finishedAt", task.getFinishedAt());
            vo.put("createdAt", task.getCreatedAt());
            grouped.computeIfAbsent(nodeKey, k -> new ArrayList<>()).add(vo);
        }
        // 组内按时间倒序（最新在最上）；时间缺失的排最后
        grouped.values().forEach(list -> list.sort((a, b) -> {
            LocalDateTime ta = timeOf(a);
            LocalDateTime tb = timeOf(b);
            if (ta == null && tb == null) return 0;
            if (ta == null) return 1;
            if (tb == null) return -1;
            return tb.compareTo(ta);
        }));
        return grouped;
    }

    /** 记录时间：优先 finishedAt（任务），否则 createdAt */
    private LocalDateTime timeOf(Map<String, Object> vo) {
        Object finished = vo.get("finishedAt");
        if (finished instanceof LocalDateTime t) return t;
        Object created = vo.get("createdAt");
        return created instanceof LocalDateTime t ? t : null;
    }

    // ────────────── 详情扩展：当前处理人 / 申请人 / 附件 ──────────────

    /** 当前处理人：currentNode 上 PENDING 任务的 assigneeId，多个逗号拼接，无则 null */
    private String currentHandler(List<Task> tasks, ProcessInstance instance) {
        String current = instance.getCurrentNode();
        if (current == null) return null;
        String joined = tasks.stream()
                .filter(t -> "PENDING".equals(t.getStatus()) && current.equals(t.getNodeKey()))
                .map(Task::getAssigneeId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }

    /** 申请人姓名：调用 mfp-org 取档案姓名，失败或不存在时用 initiatorId 兜底 */
    private String applicantName(String initiatorId) {
        if (initiatorId == null || initiatorId.isBlank()) return null;
        try {
            var resp = orgClient.getEmployee(initiatorId);
            if (resp != null && resp.isSuccess() && resp.getData() != null) {
                EmployeeDTO emp = resp.getData();
                if (emp.getName() != null && !emp.getName().isBlank()) return emp.getName();
            }
        } catch (Exception e) {
            log.debug("查询申请人姓名失败，降级为 initiatorId: {}", initiatorId, e);
        }
        return initiatorId;
    }

    /**
     * 流程附件列表：读 wf_process_attachment，补齐 nodeName / fileName / fieldLabel。
     * 字段级权限红线：无权查看的 (节点, 字段) 附件不出现在列表里；同一 (节点, 字段) 只判定一次。
     * 排序：uploadedAt 倒序（最新在最上）。
     */
    private List<Map<String, Object>> attachmentsOf(ProcessInstance instance, String viewerId,
                                                    ProcessModel model, Map<String, Object> schemaMap) {
        String instanceId = instance.getId();
        List<ProcessAttachment> rows = attachmentMapper.selectList(
                new LambdaQueryWrapper<ProcessAttachment>()
                        .eq(ProcessAttachment::getInstanceId, instanceId)
                        .orderByDesc(ProcessAttachment::getUploadedAt)
                        .orderByDesc(ProcessAttachment::getId));
        if (rows.isEmpty()) return List.of();

        Map<String, Boolean> visible = new HashMap<>();
        rows = rows.stream().filter(a -> visible.computeIfAbsent(a.getNodeKey() + "\u0001" + a.getFieldKey(),
                k -> engine.canViewAttachment(instanceId, a.getNodeKey(), a.getFieldKey(), viewerId))).toList();
        if (rows.isEmpty()) return List.of();

        List<Long> fileIds = rows.stream().map(ProcessAttachment::getFileId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, WfFile> fileMap = new LinkedHashMap<>();
        if (!fileIds.isEmpty()) {
            for (WfFile f : fileMapper.selectList(new LambdaQueryWrapper<WfFile>()
                    .in(WfFile::getId, fileIds))) {
                fileMap.put(f.getId(), f);
            }
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (ProcessAttachment a : rows) {
            WfFile f = a.getFileId() == null ? null : fileMap.get(a.getFileId());
            Map<String, Object> vo = new LinkedHashMap<>();
            vo.put("id", a.getId());
            vo.put("fileId", a.getFileId());
            vo.put("fileName", f == null ? null : f.getFileName());
            vo.put("fileType", f == null ? null : f.getFileType());
            vo.put("fileSize", f == null ? null : f.getFileSize());
            vo.put("nodeKey", a.getNodeKey());
            vo.put("nodeName", nodeNameOf(model, a.getNodeKey()));
            vo.put("fieldKey", a.getFieldKey());
            vo.put("fieldLabel", fieldLabelOf(schemaMap, a.getFieldKey()));
            vo.put("uploaderId", a.getUploaderId());
            vo.put("uploadedAt", a.getUploadedAt());
            result.add(vo);
        }
        return result;
    }

    /** 节点名：从模型取，取不到回退 nodeKey */
    private String nodeNameOf(ProcessModel model, String nodeKey) {
        if (nodeKey == null) return null;
        ProcessModel.NodeDef def = model == null || model.getNodes() == null ? null : model.node(nodeKey);
        if (def == null || def.getName() == null || def.getName().isBlank()) return nodeKey;
        return def.getName();
    }

    /** 字段名：从 formSchema 的 fields 里取 label，取不到回退 fieldKey */
    private String fieldLabelOf(Map<String, Object> schemaMap, String fieldKey) {
        if (fieldKey == null) return null;
        for (Map<String, Object> field : FormRuleEvaluator.fieldsOf(schemaMap)) {
            if (fieldKey.equals(String.valueOf(field.get("key")))) {
                return FormRuleEvaluator.fieldLabel(field, fieldKey);
            }
        }
        return fieldKey;
    }

    /**
     * 构建层级节点导航树。
     * - 节点按定义顺序 + parentKey 组成多层级（阶段/子步骤、主节点/子节点）；
     * - 状态由 trace（已流转）与 instance.currentNode（当前）推导；
     * - 内接子流程（parent_instance_id = 本实例）挂到 trigger_node_key 对应节点下，
     *   多个子流程先以「单号」为一级，再递归展开其节点树。
     */
    private List<Map<String, Object>> buildNodeTree(ProcessInstance instance, ProcessModel model,
                                                    List<Task> tasks, List<InstanceLog> trace,
                                                    String viewerId) {
        Set<String> traced = trace.stream().map(InstanceLog::getNodeKey)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        String current = instance.getCurrentNode();
        boolean terminated = "TERMINATED".equals(instance.getStatus());

        // 节点 key → 树节点
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        for (ProcessModel.NodeDef n : model.getNodes()) {
            Map<String, Object> vo = new LinkedHashMap<>();
            vo.put("key", n.getKey());
            vo.put("name", n.getName());
            vo.put("type", n.getType());
            String status = terminated ? "TERMINATED"
                    : (n.getKey().equals(current) ? "CURRENT"
                    : (traced.contains(n.getKey()) ? "DONE" : "WAIT"));
            vo.put("status", status);
            vo.put("parentKey", n.getParentKey());
            vo.put("level", n.getLevel());
            vo.put("tag", n.getTag());
            vo.put("tagColor", n.getTagColor());
            vo.put("description", n.getDescription());
            vo.put("children", new ArrayList<Map<String, Object>>());
            byKey.put(n.getKey(), vo);
        }
        // 按 parentKey 组装父子关系
        List<Map<String, Object>> roots = new ArrayList<>();
        for (ProcessModel.NodeDef n : model.getNodes()) {
            Map<String, Object> vo = byKey.get(n.getKey());
            Map<String, Object> parent = n.getParentKey() == null ? null : byKey.get(n.getParentKey());
            if (parent != null) ((List<Map<String, Object>>) parent.get("children")).add(vo);
            else roots.add(vo);
        }

        // 内接子流程：挂到触发节点下；多个先显示单号层级
        List<ProcessInstance> children = instanceMapper.selectList(new LambdaQueryWrapper<ProcessInstance>()
                .eq(ProcessInstance::getParentInstanceId, instance.getId())
                .orderByAsc(ProcessInstance::getCreatedAt));
        Map<String, List<ProcessInstance>> byTrigger = children.stream()
                .collect(Collectors.groupingBy(ProcessInstance::getTriggerNodeKey,
                        LinkedHashMap::new, Collectors.toList()));
        byTrigger.forEach((triggerKey, subs) -> {
            Map<String, Object> anchor = byKey.get(triggerKey);
            List<Map<String, Object>> target = anchor == null ? roots
                    : (List<Map<String, Object>>) anchor.get("children");
            for (ProcessInstance sub : subs) {
                Map<String, Object> group = new LinkedHashMap<>();
                group.put("key", sub.getId());
                group.put("name", sub.getId());          // 单号作为一级
                group.put("type", "SUBFLOW");
                group.put("status", sub.getStatus());
                group.put("title", sub.getTitle());
                group.put("instanceId", sub.getId());
                group.put("children", subNodeTree(sub, viewerId));
                target.add(group);
            }
        });
        return roots;
    }

    /** 递归构建子流程自身的节点树（已办结/运行中节点按子流程 trace 判定） */
    private List<Map<String, Object>> subNodeTree(ProcessInstance sub, String viewerId) {
        ProcessDefinition subDef = definitionMapper.selectById(sub.getDefinitionId());
        if (subDef == null) return List.of();
        ProcessModel model = engine.parseModel(subDef);
        List<InstanceLog> subTrace = logMapper.selectList(new LambdaQueryWrapper<InstanceLog>()
                .eq(InstanceLog::getInstanceId, sub.getId()).orderByAsc(InstanceLog::getId));
        Set<String> traced = subTrace.stream().map(InstanceLog::getNodeKey)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        for (ProcessModel.NodeDef n : model.getNodes()) {
            Map<String, Object> vo = new LinkedHashMap<>();
            vo.put("key", n.getKey());
            vo.put("name", n.getName());
            vo.put("type", n.getType());
            vo.put("status", n.getKey().equals(sub.getCurrentNode()) ? "CURRENT"
                    : (traced.contains(n.getKey()) ? "DONE" : "WAIT"));
            vo.put("parentKey", n.getParentKey());
            vo.put("tag", n.getTag());
            vo.put("tagColor", n.getTagColor());
            vo.put("description", n.getDescription());
            vo.put("children", new ArrayList<Map<String, Object>>());
            byKey.put(n.getKey(), vo);
        }
        List<Map<String, Object>> roots = new ArrayList<>();
        for (ProcessModel.NodeDef n : model.getNodes()) {
            Map<String, Object> vo = byKey.get(n.getKey());
            Map<String, Object> parent = n.getParentKey() == null ? null : byKey.get(n.getParentKey());
            if (parent != null) ((List<Map<String, Object>>) parent.get("children")).add(vo);
            else roots.add(vo);
        }
        return roots;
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
        Map<String, Object> schemaMap = node != null && node.getFormKey() != null
                ? formSchemaByKey(node.getFormKey()) : formSchemaOf(engine.formIdOf(instance, def));
        Map<String, Object> filtered = viewDataWithKeys(instance, node, data, viewerId, schemaMap);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("task", task);
        result.put("instance", instance);
        result.put("definition", Map.of("name", def.getName(), "version", def.getVersion()));
        result.put("formSchema", schemaMap);
        result.put("formData", filtered);
        result.put("trace", logMapper.selectList(new LambdaQueryWrapper<InstanceLog>()
                .eq(InstanceLog::getInstanceId, instance.getId()).orderByAsc(InstanceLog::getId)));
        return result;
    }

    /**
     * 读取裁剪 + 可见空字段补 null（V1.2 U1）：
     * schema 与响应 key 集合均不变，只在 formData 内补上「可见但无值」的键。
     * 前端 visibleKeys = Object.keys(modelValue) 因此精确等于服务端裁剪结果。
     */
    private Map<String, Object> viewDataWithKeys(ProcessInstance instance, ProcessModel.NodeDef node,
                                                  Map<String, Object> data, String viewerId,
                                                  Map<String, Object> schemaMap) {
        Map<String, Object> seed = new LinkedHashMap<>();
        for (String key : FormRuleEvaluator.fieldKeys(schemaMap)) seed.put(key, null);
        Map<String, FieldPermDef> perms = node == null ? null : node.getFieldPerm();
        UserRelation rel = engine.relationOf(instance, viewerId);
        Map<String, Object> visible = FieldPermissionEvaluator.filterForView(perms, seed, rel);

        Map<String, Object> result = new LinkedHashMap<>(engine.viewData(instance, node, data, viewerId));
        for (String key : visible.keySet()) result.putIfAbsent(key, null);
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
