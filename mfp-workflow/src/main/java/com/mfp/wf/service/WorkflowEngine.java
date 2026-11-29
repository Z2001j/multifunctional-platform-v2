package com.mfp.wf.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.mfp.api.event.OrgEvent;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.json.JsonUtil;
import com.mfp.common.web.AuditPublisher;
import com.mfp.wf.engine.AssigneeResolver;
import com.mfp.wf.engine.ButtonRuleEvaluator;
import com.mfp.wf.engine.ConditionEvaluator;
import com.mfp.wf.engine.FieldPermissionEvaluator;
import com.mfp.wf.engine.FieldPermissionEvaluator.UserRelation;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.entity.*;
import com.mfp.wf.kafka.WfEventPublisher;
import com.mfp.wf.mapper.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 自研流程引擎（FR-WF / FR-RUN）：
 * 创建实例 → 节点推进（条件路由）→ 任务生成（处理人解析+按钮快照）→ 审批动作 → 办结/元数据同步
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowEngine {

    public static final List<String> ALLOWED_BUTTONS =
            List.of("SUBMIT", "AGREE", "REJECT", "TRANSFER", "RECALL", "TERMINATE", "SAVE", "URGE");

    private final ProcessDefinitionMapper definitionMapper;
    private final FormDefinitionMapper formMapper;
    private final ProcessInstanceMapper instanceMapper;
    private final TaskMapper taskMapper;
    private final InstanceLogMapper logMapper;
    private final FormDataMapper formDataMapper;
    private final MetaBindingMapper bindingMapper;
    private final MetaSyncLogMapper syncLogMapper;
    private final SurveyTargetMapper surveyTargetMapper;
    private final AssigneeResolver assigneeResolver;
    private final WfEventPublisher publisher;
    private final AuditPublisher auditPublisher;

    private static final AtomicLong SEQ = new AtomicLong(0);

    // ════════════════ 创建实例（FR-WF-03/04，业务 API 与手动发起共用） ════════════════
    @Transactional
    public ProcessInstance startInstance(ProcessDefinition def, String bizType, String bizId,
                                         String title, Map<String, Object> formData,
                                         String initiatorId, List<String> surveyTargets) {
        ProcessModel model = parseModel(def);
        validateStart(def, model);

        ProcessInstance instance = new ProcessInstance();
        instance.setId(newId("PI"));
        instance.setDefinitionId(def.getId());
        instance.setBizType(bizType);
        instance.setBizId(bizId);
        instance.setTitle(title);
        instance.setInitiatorId(initiatorId);
        instance.setStatus("RUNNING");
        instance.setCurrentNode(model.getNodes().get(0).getKey());
        instanceMapper.insert(instance);

        FormData fd = saveFormData(null, instance.getId(), null, def.getFormId(), formData, initiatorId);
        instance.setFormDataId(fd.getId());
        instanceMapper.updateById(instance);

        writeLog(instance, "start", "发起", "CREATE", initiatorId, null, null);

        // 问卷形态：为每个人生成填写任务
        if (surveyTargets != null && !surveyTargets.isEmpty()) {
            for (String empId : surveyTargets) {
                createTask(instance, def, model.node("start"), formData, empId, 0);
            }
            publisher.processEvent("INSTANCE_CREATED", instance.getId(), Map.of("title", title));
            return instance;
        }

        advance(instance, def, model, parseData(fd), "start", 0);
        publisher.processEvent("INSTANCE_CREATED", instance.getId(), Map.of("title", title));
        return instance;
    }

    // ════════════════ 节点推进 ════════════════
    void advance(ProcessInstance instance, ProcessDefinition def, ProcessModel model,
                 Map<String, Object> data, String fromNode, int depth) {
        if (depth > 20) throw new BizException(ErrorCode.W_DEF_INVALID, "流程推进超过深度限制，请检查流程连线");
        List<ProcessModel.FlowDef> flows = model.flowsFrom(fromNode);
        if (flows.isEmpty()) {
            throw new BizException(ErrorCode.W_DEF_INVALID, "节点 " + fromNode + " 无出线");
        }
        ProcessModel.FlowDef chosen = null;
        for (ProcessModel.FlowDef f : flows) {
            if (f.getCondition() == null || ConditionEvaluator.eval(f.getCondition(), data)) {
                chosen = f;
                break;
            }
        }
        if (chosen == null) {
            throw new BizException(ErrorCode.W_DEF_INVALID, "节点 " + fromNode + " 出线条件均不满足");
        }
        ProcessModel.NodeDef next = model.node(chosen.getTo());
        if (next == null) throw new BizException(ErrorCode.W_DEF_INVALID, "连线目标节点不存在: " + chosen.getTo());

        instance.setPrevNode(instance.getCurrentNode());
        instance.setCurrentNode(next.getKey());
        instanceMapper.updateById(instance);

        switch (next.getType()) {
            case "END" -> complete(instance, def, data);
            case "EXCLUSIVE_GATEWAY" -> advance(instance, def, model, data, next.getKey(), depth + 1);
            case "PARALLEL_GATEWAY" -> {
                // 简化实现：并行分支顺序展开（各分支节点任务均生成；汇合语义待后续版本）
                for (ProcessModel.FlowDef f : model.flowsFrom(next.getKey())) {
                    advance(instance, def, model, data, f.getTo(), depth + 1);
                }
            }
            case "CC" -> {
                List<String> ccs = assigneeResolver.resolve(next.getAssignee(),
                        new AssigneeResolver.ResolveContext(instance.getInitiatorId(), data));
                for (String cc : ccs) {
                    writeLog(instance, next.getKey(), next.getName(), "CC", instance.getInitiatorId(), cc, null);
                }
                advance(instance, def, model, data, next.getKey(), depth + 1);
            }
            case "SERVICE" -> {
                // 系统自动节点：本期记录日志后继续推进（预留业务执行器扩展点）
                writeLog(instance, next.getKey(), next.getName(), "SERVICE", "system", null, "自动执行");
                advance(instance, def, model, data, next.getKey(), depth + 1);
            }
            case "APPROVAL", "HANDLE" -> {
                if (Boolean.FALSE.equals(next.getTodo())) {
                    // 节点配置不生成待办 → 自动通过
                    writeLog(instance, next.getKey(), next.getName(), "SERVICE", "system", null, "免审节点自动通过");
                    advance(instance, def, model, data, next.getKey(), depth + 1);
                    return;
                }
                createTasksAtNode(instance, def, model, next, data);
            }
            default -> throw new BizException(ErrorCode.W_DEF_INVALID, "不支持的节点类型: " + next.getType());
        }
    }

    /** 在指定节点按处理人解析与策略生成任务（ANY 或签 / ALL 会签 / SEQUENCE 依次） */
    private void createTasksAtNode(ProcessInstance instance, ProcessDefinition def,
                                   ProcessModel model, ProcessModel.NodeDef node, Map<String, Object> data) {
        List<String> assignees = assigneeResolver.resolve(node.getAssignee(),
                new AssigneeResolver.ResolveContext(instance.getInitiatorId(), data));
        if (assignees.isEmpty()) {
            throw new BizException(ErrorCode.W_NODE_CONFIG_MISSING,
                    "节点【" + node.getName() + "】处理人解析结果为空");
        }
        String policy = node.getAssignee().getPolicy() == null ? "ANY" : node.getAssignee().getPolicy();
        switch (policy) {
            case "ANY", "ALL" -> assignees.forEach(a -> createTask(instance, def, node, data, a, 0));
            case "SEQUENCE" -> createTask(instance, def, node, data, assignees.get(0), 1);
            default -> throw new BizException(ErrorCode.W_DEF_INVALID, "未知处理策略: " + policy);
        }
    }

    private void createTask(ProcessInstance instance, ProcessDefinition def,
                            ProcessModel.NodeDef node, Map<String, Object> data,
                            String assigneeId, int seqIndex) {
        List<String> buttons = ButtonRuleEvaluator.resolve(node, instance.getStatus(), userRoles(assigneeId));
        Task task = new Task();
        task.setId(newId("TK"));
        task.setInstanceId(instance.getId());
        task.setNodeKey(node.getKey());
        task.setNodeName(node.getName());
        task.setAssigneeId(assigneeId);
        task.setStatus("PENDING");
        task.setButtons(JsonUtil.toJson(buttons));
        if (node.getTimeoutHours() != null) {
            task.setDeadline(LocalDateTime.now().plusHours(node.getTimeoutHours()));
        }
        task.setUrgeCount(0);
        task.setCreatedAt(LocalDateTime.now());
        taskMapper.insert(task);

        if (seqIndex > 0) {
            task.setTargetId(String.valueOf(seqIndex));  // SEQUENCE 顺序索引
            taskMapper.updateById(task);
        }

        publisher.todoCreated(task.getId(), assigneeId,
                instance.getTitle() + " · " + node.getName());
        if (node.getMessage() != null && node.getMessage().getTemplate() != null) {
            publisher.sendMessage(node.getMessage().getTemplate(), Map.of(
                    "empId", assigneeId,
                    "title", instance.getTitle(),
                    "nodeName", node.getName(),
                    "taskId", task.getId(),
                    "instanceId", instance.getId(),
                    "initiatorId", instance.getInitiatorId()
            ));
        }
    }

    // ════════════════ 任务处理（FR-WF-11 按钮语义） ════════════════
    @Transactional
    public Task completeTask(String taskId, String action, String opinion,
                             Map<String, Object> formData, String targetNodeId, String transferTo,
                             String operatorId) {
        Task task = requireTask(taskId);
        ProcessInstance instance = requireInstance(task.getInstanceId());
        ProcessDefinition def = requireDefinition(instance.getDefinitionId());
        ProcessModel model = parseModel(def);
        ProcessModel.NodeDef node = model.node(task.getNodeKey());

        checkInstanceRunning(instance);
        checkButtonAllowed(task, action);
        requireAssignee(task, operatorId);

        switch (action) {
            case "SAVE" -> {
                mergeFormData(instance, def, node, formData, operatorId, task);
                writeLog(instance, node.getKey(), node.getName(), "SAVE", operatorId, null, "保存草稿");
                return task;
            }
            case "AGREE" -> {
                Map<String, Object> merged = mergeFormData(instance, def, node, formData, operatorId, task);
                String policy = node.getAssignee().getPolicy() == null ? "ANY" : node.getAssignee().getPolicy();

                // 策略判定：是否可以推进（会签未齐/依次审批未到末位则不推进）
                boolean shouldAdvance = switch (policy) {
                    case "ANY" -> {
                        task.setStatus("AGREED");
                        task.setOpinion(opinion);
                        task.setFinishedAt(LocalDateTime.now());
                        taskMapper.updateById(task);
                        voidPendingOfNode(instance, node.getKey(), task.getId());
                        yield true;
                    }
                    case "ALL" -> {
                        long pendingOthers = taskMapper.selectCount(new LambdaQueryWrapper<Task>()
                                .eq(Task::getInstanceId, instance.getId())
                                .eq(Task::getNodeKey, node.getKey())
                                .eq(Task::getStatus, "PENDING"));
                        if (pendingOthers > 0) {
                            task.setStatus("AGREED");
                            task.setOpinion(opinion);
                            task.setFinishedAt(LocalDateTime.now());
                            taskMapper.updateById(task);
                            writeLog(instance, node.getKey(), node.getName(), "AGREE", operatorId,
                                    null, opinion == null ? "同意（会签待其余处理人）" : opinion);
                            yield false;
                        }
                        task.setStatus("AGREED");
                        task.setOpinion(opinion);
                        task.setFinishedAt(LocalDateTime.now());
                        taskMapper.updateById(task);
                        yield true;
                    }
                    case "SEQUENCE" -> {
                        List<String> assignees = assigneeResolver.resolve(node.getAssignee(),
                                new AssigneeResolver.ResolveContext(instance.getInitiatorId(), currentData(instance)));
                        int idx = task.getTargetId() == null ? 1 : Integer.parseInt(task.getTargetId());
                        if (idx < assignees.size()) {
                            task.setStatus("AGREED");
                            task.setOpinion(opinion);
                            task.setFinishedAt(LocalDateTime.now());
                            taskMapper.updateById(task);
                            writeLog(instance, node.getKey(), node.getName(), "AGREE", operatorId,
                                    null, opinion == null ? "同意（依次审批）" : opinion);
                            createTask(instance, def, node, currentData(instance), assignees.get(idx), idx + 1);
                            yield false;
                        }
                        task.setStatus("AGREED");
                        task.setOpinion(opinion);
                        task.setFinishedAt(LocalDateTime.now());
                        taskMapper.updateById(task);
                        yield true;
                    }
                    default -> throw new BizException(ErrorCode.W_DEF_INVALID, "未知处理策略: " + policy);
                };

                writeLog(instance, node.getKey(), node.getName(), "AGREE", operatorId,
                        null, opinion == null ? "同意" : opinion);
                if (shouldAdvance) {
                    advance(instance, def, model, merged, node.getKey(), 0);
                }
                return task;
            }
            case "REJECT" -> {
                task.setStatus("REJECTED");
                task.setOpinion(opinion);
                task.setFinishedAt(LocalDateTime.now());
                taskMapper.updateById(task);
                writeLog(instance, node.getKey(), node.getName(), "REJECT", operatorId, null,
                        opinion == null ? "驳回" : opinion);
                // 驳回目标：指定节点 > 上一节点 > 发起节点
                String target = targetNodeId != null && !targetNodeId.isBlank()
                        ? targetNodeId
                        : (instance.getPrevNode() != null && !instance.getPrevNode().equals("start")
                            ? instance.getPrevNode() : "start");
                voidPendingOfNode(instance, task.getNodeKey());
                Map<String, Object> data = currentData(instance);
                advance(instance, def, model, data, target, 0);
                notifyInitiator(instance, "你的流程单【" + instance.getTitle() + "】被驳回：" + (opinion == null ? "" : opinion));
                return task;
            }
            case "TRANSFER" -> {
                if (transferTo == null || transferTo.isBlank()) {
                    throw new BizException(ErrorCode.PARAM_ERROR, "转审需指定转办人");
                }
                task.setStatus("TRANSFERRED");
                task.setOpinion(opinion);
                task.setFinishedAt(LocalDateTime.now());
                taskMapper.updateById(task);
                writeLog(instance, node.getKey(), node.getName(), "TRANSFER", operatorId, transferTo, opinion);
                // 原节点重建任务（转办链留痕于日志）
                Task t2 = createTransferredTask(instance, def, node, task, transferTo, operatorId, "转审");
                return t2;
            }
            default -> throw new BizException(ErrorCode.W_BUTTON_NOT_ALLOWED, "不支持的动作: " + action);
        }
    }

    /** 原任务 VOIDED/TRANSFERRED 后为承接人创建同节点新任务（转审/离职转交共用） */
    Task createTransferredTask(ProcessInstance instance, ProcessDefinition def,
                               ProcessModel.NodeDef node, Task old, String toEmpId,
                               String operator, String reason) {
        List<String> buttons = ButtonRuleEvaluator.resolve(node, instance.getStatus(), userRoles(toEmpId));
        Task t2 = new Task();
        t2.setId(newId("TK"));
        t2.setInstanceId(instance.getId());
        t2.setNodeKey(old.getNodeKey());
        t2.setNodeName(old.getNodeName());
        t2.setAssigneeId(toEmpId);
        t2.setStatus("PENDING");
        t2.setButtons(JsonUtil.toJson(buttons));
        t2.setUrgeCount(0);
        t2.setCreatedAt(LocalDateTime.now());
        if (node.getTimeoutHours() != null) t2.setDeadline(LocalDateTime.now().plusHours(node.getTimeoutHours()));
        taskMapper.insert(t2);
        writeLog(instance, old.getNodeKey(), old.getNodeName(), "TRANSFER", operator, toEmpId, reason);
        publisher.todoCreated(t2.getId(), toEmpId, instance.getTitle() + " · " + old.getNodeName());
        return t2;
    }

    /** 待办整体转交（离职 TRANSFER 策略，org 事件联动） */
    @Transactional
    public void reassign(Task task, String toEmpId) {
        ProcessInstance instance = requireInstance(task.getInstanceId());
        ProcessDefinition def = requireDefinition(instance.getDefinitionId());
        ProcessModel model = parseModel(def);
        ProcessModel.NodeDef node = model.node(task.getNodeKey());
        task.setStatus("VOIDED");
        task.setFinishedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        createTransferredTask(instance, def, node, task, toEmpId, "system", "离职转交");
    }

    /** 保存草稿（不流转，FR-WF-11 保存按钮语义） */
    @Transactional
    public void saveDraft(String taskId, Map<String, Object> formData, String operatorId) {
        Task task = requireTask(taskId);
        ProcessInstance instance = requireInstance(task.getInstanceId());
        checkInstanceRunning(instance);
        requireAssignee(task, operatorId);
        ProcessDefinition def = requireDefinition(instance.getDefinitionId());
        ProcessModel model = parseModel(def);
        ProcessModel.NodeDef node = model.node(task.getNodeKey());
        mergeFormData(instance, def, node, formData, operatorId, task);
        writeLog(instance, node.getKey(), node.getName(), "SAVE", operatorId, null, "保存草稿");
    }

    /** 全量转交某员工待办（离职 TRANSFER 策略） */
    @Transactional
    public int reassignAll(String fromEmpId, String toEmpId) {
        List<Task> pendings = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getAssigneeId, fromEmpId).eq(Task::getStatus, "PENDING"));
        for (Task t : pendings) {
            reassign(t, toEmpId);
        }
        return pendings.size();
    }

    /** 撤单某发起人的全部运行中实例（离职 TERMINATE 策略） */
    @Transactional
    public int terminateAllByInitiator(String initiatorId, String reason) {
        List<ProcessInstance> runnings = instanceMapper.selectList(new LambdaQueryWrapper<ProcessInstance>()
                .eq(ProcessInstance::getInitiatorId, initiatorId)
                .eq(ProcessInstance::getStatus, "RUNNING"));
        for (ProcessInstance pi : runnings) {
            try {
                terminate(pi.getId(), "system", reason);
            } catch (Exception e) {
                log.warn("撤单失败({}): {}", pi.getId(), e.getMessage());
            }
        }
        return runnings.size();
    }

    // ════════════════ 撤回 / 撤单 / 催办 ════════════════
    /** 撤回：仅当目标任务尚未产生任何动作（仍 PENDING）时允许（FR-WF-11） */
    @Transactional
    public void recall(String instanceId, String operatorId) {
        ProcessInstance instance = requireInstance(instanceId);
        checkInstanceRunning(instance);
        List<Task> pendings = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instanceId).eq(Task::getStatus, "PENDING"));
        if (pendings.isEmpty() || pendings.stream().anyMatch(t -> !"PENDING".equals(t.getStatus()))) {
            throw new BizException(ErrorCode.W_RECALL_NOT_ALLOWED);
        }
        // 仅发起人或上一节点处理人可撤回
        boolean allowed = operatorId.equals(instance.getInitiatorId());
        if (!allowed) {
            allowed = !logMapper.selectList(new LambdaQueryWrapper<InstanceLog>()
                            .eq(InstanceLog::getInstanceId, instanceId)
                            .eq(InstanceLog::getAction, "AGREE")
                            .orderByDesc(InstanceLog::getId))
                    .stream().filter(l -> operatorId.equals(l.getOperatorId())).toList().isEmpty();
        }
        if (!allowed) {
            throw new BizException(ErrorCode.A_NO_PERMISSION, "仅发起人或上一处理人可撤回");
        }
        String backTo = instance.getPrevNode() == null ? "start" : instance.getPrevNode();
        pendings.forEach(t -> {
            t.setStatus("RECALLED");
            t.setFinishedAt(LocalDateTime.now());
            taskMapper.updateById(t);
            publisher.todoCancelled(t.getId(), t.getAssigneeId());
        });
        writeLog(instance, instance.getCurrentNode(), null, "RECALL", operatorId, null, "撤回到 " + backTo);
        ProcessDefinition def = requireDefinition(instance.getDefinitionId());
        ProcessModel model = parseModel(def);
        instance.setCurrentNode(backTo);
        instanceMapper.updateById(instance);
        advance(instance, def, model, currentData(instance), backTo, 0);
    }

    /** 撤单（终止实例，FR-WF-11）：全部待办作废并通知 */
    @Transactional
    public void terminate(String instanceId, String operatorId, String reason) {
        ProcessInstance instance = requireInstance(instanceId);
        checkInstanceRunning(instance);
        boolean allowed = operatorId.equals(instance.getInitiatorId())
                || userRoles(operatorId).contains("WF_ADMIN")
                || userRoles(operatorId).contains("SYS_ADMIN");
        if (!allowed) throw new BizException(ErrorCode.A_NO_PERMISSION, "无撤单权限");

        List<Task> pendings = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instanceId).eq(Task::getStatus, "PENDING"));
        pendings.forEach(t -> {
            t.setStatus("VOIDED");
            t.setFinishedAt(LocalDateTime.now());
            taskMapper.updateById(t);
            publisher.todoCancelled(t.getId(), t.getAssigneeId());
        });
        instance.setStatus("TERMINATED");
        instance.setCompletedAt(LocalDateTime.now());
        instanceMapper.updateById(instance);
        writeLog(instance, instance.getCurrentNode(), null, "TERMINATE", operatorId, null, reason);
        publisher.processEvent("INSTANCE_TERMINATED", instanceId, Map.of("reason", reason == null ? "" : reason));
    }

    /** 催办（FR-WF-11）：向当前节点处理人发送催办消息并记录次数 */    @Transactional
    public int urge(String instanceId, String operatorId) {
        ProcessInstance instance = requireInstance(instanceId);
        checkInstanceRunning(instance);
        List<Task> pendings = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instanceId).eq(Task::getStatus, "PENDING"));
        if (pendings.isEmpty()) throw new BizException(ErrorCode.W_INSTANCE_FINISHED, "无待处理任务");
        for (Task t : pendings) {
            t.setUrgeCount((t.getUrgeCount() == null ? 0 : t.getUrgeCount()) + 1);
            taskMapper.updateById(t);
            publisher.sendMessage("urge", Map.of(
                    "empId", t.getAssigneeId(),
                    "title", instance.getTitle(),
                    "nodeName", t.getNodeName(),
                    "instanceId", instanceId,
                    "urgedBy", operatorId
            ));
        }
        writeLog(instance, instance.getCurrentNode(), null, "URGE", operatorId, null, "催办 " + pendings.size() + " 人");
        return pendings.size();
    }

    // ════════════════ 办结与元数据同步（FR-WF-07） ════════════════
    private void complete(ProcessInstance instance, ProcessDefinition def,
                          Map<String, Object> data) {
        instance.setStatus("COMPLETED");
        instance.setCompletedAt(LocalDateTime.now());
        instanceMapper.updateById(instance);
        writeLog(instance, "end", "结束", "AGREE", "system", null, "办结");

        notifyInitiator(instance, "你的流程单【" + instance.getTitle() + "】已办结");
        publisher.processEvent("INSTANCE_COMPLETED", instance.getId(), Map.of("title", instance.getTitle()));

        // 元数据绑定同步（审批通过时）
        syncMetadata(def, instance, data, "ON_APPROVE");
    }

    public void syncMetadata(ProcessDefinition def, ProcessInstance instance,
                             Map<String, Object> data, String trigger) {
        List<MetaBinding> bindings = bindingMapper.selectList(new LambdaQueryWrapper<MetaBinding>()
                .eq(MetaBinding::getDefinitionId, def.getId())
                .eq(MetaBinding::getStatus, "ENABLED"));
        for (MetaBinding b : bindings) {
            if (trigger != null && !b.getSyncMode().equals(trigger)) continue;
            Object value = data == null ? null : data.get(b.getFieldKey());
            Map<String, Object> payload = Map.of(
                    "bizType", def.getBizType(), "bizId", instance.getBizId() == null ? "" : instance.getBizId(),
                    "bizTable", b.getBizTable(), "bizColumn", b.getBizColumn(),
                    "fieldKey", b.getFieldKey(), "value", value == null ? "" : value,
                    "instanceId", instance.getId(), "msgId", newId("SYNC"));
            MetaSyncLog slog = new MetaSyncLog();
            slog.setInstanceId(instance.getId());
            slog.setBindingId(b.getId());
            slog.setStatus("SENT");
            slog.setRetryCount(0);
            slog.setPayload(JsonUtil.toJson(payload));
            slog.setCreatedAt(LocalDateTime.now());
            syncLogMapper.insert(slog);
            publisher.metaSync(instance.getId() + ":" + b.getId(), payload);
        }
    }

    // ════════════════ 字段级权限执行（FR-WF-12 安全红线） ════════════════
    public UserRelation relationOf(ProcessInstance instance, String viewerId) {
        boolean initiator = viewerId.equals(instance.getInitiatorId());
        List<Task> tasks = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instance.getId()));
        boolean current = tasks.stream().anyMatch(t ->
                viewerId.equals(t.getAssigneeId()) && "PENDING".equals(t.getStatus()));
        boolean historical = tasks.stream().anyMatch(t ->
                viewerId.equals(t.getAssigneeId()) && !"PENDING".equals(t.getStatus())
                        && !"VOIDED".equals(t.getStatus()) && !"RECALLED".equals(t.getStatus()));
        return new UserRelation(initiator, current, historical, userRoles(viewerId));
    }

    /** 实例详情访问权限（FR-WF-12 流程级） */
    public void checkInstanceVisible(ProcessInstance instance, String viewerId) {
        if (viewerId.equals(instance.getInitiatorId())) return;
        UserRelation rel = relationOf(instance, viewerId);
        if (rel.currentAssignee() || rel.historicalAssignee()) return;
        var roles = userRoles(viewerId);
        if (roles.contains("WF_ADMIN") || roles.contains("SYS_ADMIN")) return;
        // 问卷填写人可见自己的问卷
        if ("SURVEY".equals(instance.getBizType())) {
            long n = surveyTargetMapper.selectCount(new LambdaQueryWrapper<SurveyTarget>()
                    .eq(SurveyTarget::getInstanceId, instance.getId())
                    .eq(SurveyTarget::getEmpId, viewerId));
            if (n > 0) return;
        }
        throw new BizException(ErrorCode.A_NO_PERMISSION, "无权查看该流程单");
    }

    /** 按当前用户视角裁剪表单数据（读取/导出路径） */
    public Map<String, Object> viewData(ProcessInstance instance, ProcessModel.NodeDef node,
                                        Map<String, Object> data, String viewerId) {
        UserRelation rel = relationOf(instance, viewerId);
        return FieldPermissionEvaluator.filterForView(
                node == null ? null : node.getFieldPerm(), data, rel);
    }

    /** 写入路径：仅接受有权编辑字段 */
    Map<String, Object> mergeFormData(ProcessInstance instance, ProcessDefinition def,
                                      ProcessModel.NodeDef node, Map<String, Object> incoming,
                                      String operatorId, Task task) {
        FormData fd = task == null || task.getFormDataId() == null
                ? (instance.getFormDataId() == null ? null
                    : formDataMapper.selectById(instance.getFormDataId()))
                : formDataMapper.selectById(task.getFormDataId());
        Map<String, Object> current = fd == null ? new LinkedHashMap<>()
                : JsonUtil.fromJson(fd.getData(), new TypeReference<Map<String, Object>>() {
                });
        UserRelation rel = relationOf(instance, operatorId);
        Set<String> dropped = new LinkedHashSet<>();
        Map<String, Object> allowed = FieldPermissionEvaluator.filterForEdit(
                node == null ? null : node.getFieldPerm(), incoming, rel, dropped);
        current.putAll(allowed);

        if (fd == null) {
            fd = saveFormData(def.getFormId(), instance.getId(), task == null ? null : task.getId(),
                    def.getFormId(), current, operatorId);
            if (task != null && task.getFormDataId() == null) {
                task.setFormDataId(fd.getId());
                taskMapper.updateById(task);
            } else if (instance.getFormDataId() == null) {
                instance.setFormDataId(fd.getId());
                instanceMapper.updateById(instance);
            }
        } else {
            fd.setData(JsonUtil.toJson(current));
            fd.setVersion(fd.getVersion() == null ? 1 : fd.getVersion() + 1);
            fd.setUpdatedBy(operatorId);
            fd.setUpdatedAt(LocalDateTime.now());
            formDataMapper.updateById(fd);
        }
        return current;
    }

    Map<String, Object> currentData(ProcessInstance instance) {
        if (instance.getFormDataId() == null) return Map.of();
        FormData fd = formDataMapper.selectById(instance.getFormDataId());
        return fd == null ? Map.of()
                : JsonUtil.fromJson(fd.getData(), new TypeReference<Map<String, Object>>() {
                });
    }

    Map<String, Object> parseData(FormData fd) {
        if (fd == null || fd.getData() == null) return Map.of();
        return JsonUtil.fromJson(fd.getData(), new TypeReference<Map<String, Object>>() {
        });
    }

    /** 公开表单数据写入（问卷填写等场景） */
    @Transactional
    public FormData createFormData(Long formId, String instanceId, String taskId,
                                   Map<String, Object> data, String operator) {
        FormData fd = new FormData();
        fd.setFormId(formId);
        fd.setInstanceId(instanceId);
        fd.setTaskId(taskId);
        fd.setData(JsonUtil.toJson(data == null ? Map.of() : data));
        fd.setVersion(0);
        fd.setUpdatedBy(operator);
        fd.setUpdatedAt(LocalDateTime.now());
        formDataMapper.insert(fd);
        return fd;
    }

    FormData saveFormData(Long formId, String instanceId, String taskId, Long defFormId,
                          Map<String, Object> data, String operator) {
        FormData fd = new FormData();
        fd.setFormId(formId != null ? formId : defFormId);
        fd.setInstanceId(instanceId);
        fd.setTaskId(taskId);
        fd.setData(JsonUtil.toJson(data == null ? Map.of() : data));
        fd.setVersion(0);
        fd.setUpdatedBy(operator);
        fd.setUpdatedAt(LocalDateTime.now());
        formDataMapper.insert(fd);
        return fd;
    }

    // ════════════════ 校验与工具 ════════════════
    private void validateStart(ProcessDefinition def, ProcessModel model) {
        if (model.getNodes() == null || model.getNodes().isEmpty()
                || !"START".equals(model.getNodes().get(0).getType())) {
            throw new BizException(ErrorCode.W_DEF_INVALID, "定义缺少开始节点");
        }
    }

    /** 发布校验：连通性/节点配置完整/表达式可解析/按钮合法（FR-WF-02） */
    public List<Map<String, Object>> validateDefinition(ProcessModel model) {
        List<Map<String, Object>> issues = new ArrayList<>();
        if (model.getNodes() == null || model.getNodes().isEmpty()) {
            issues.add(Map.of("level", "ERROR", "item", "定义无节点"));
            return issues;
        }
        Set<String> keys = new LinkedHashSet<>();
        model.getNodes().forEach(n -> keys.add(n.getKey()));
        if (model.getNodes().stream().noneMatch(n -> "START".equals(n.getType()))) {
            issues.add(Map.of("level", "ERROR", "item", "缺少开始节点"));
        }
        if (model.getNodes().stream().noneMatch(n -> "END".equals(n.getType()))) {
            issues.add(Map.of("level", "ERROR", "item", "缺少结束节点"));
        }
        // 连通性 BFS
        if (model.getFlows() != null && model.getNodes() != null) {
            String start = model.getNodes().get(0).getKey();
            Set<String> reached = new LinkedHashSet<>(Set.of(start));
            Deque<String> queue = new ArrayDeque<>(List.of(start));
            while (!queue.isEmpty()) {
                String cur = queue.poll();
                for (ProcessModel.FlowDef f : model.flowsFrom(cur)) {
                    if (reached.add(f.getTo())) queue.add(f.getTo());
                }
            }
            for (ProcessModel.NodeDef n : model.getNodes()) {
                if (!"END".equals(n.getType()) && !reached.contains(n.getKey())) {
                    issues.add(Map.of("level", "ERROR", "item", "节点【" + n.getName() + "】不可达（未连线）"));
                }
            }
            model.getFlows().forEach(f -> {
                if (!keys.contains(f.getFrom()) || !keys.contains(f.getTo())) {
                    issues.add(Map.of("level", "ERROR", "item",
                            "连线 " + f.getFrom() + "→" + f.getTo() + " 引用了不存在的节点"));
                }
                if (f.getCondition() != null) {
                    try {
                        ConditionEvaluator.validate(f.getCondition());
                    } catch (Exception e) {
                        issues.add(Map.of("level", "ERROR", "item",
                                "连线条件不可解析: " + f.getCondition()));
                    }
                }
            });
        } else {
            issues.add(Map.of("level", "ERROR", "item", "定义无连线"));
        }
        for (ProcessModel.NodeDef n : model.getNodes()) {
            if (("APPROVAL".equals(n.getType()) || "HANDLE".equals(n.getType()))) {
                if (n.getAssignee() == null || n.getAssignee().getType() == null) {
                    issues.add(Map.of("level", "ERROR", "item", "节点【" + n.getName() + "】未配置处理人"));
                } else if ("CONDITION".equals(n.getAssignee().getType()) && n.getAssignee().getThen() == null) {
                    issues.add(Map.of("level", "ERROR", "item", "节点【" + n.getName() + "】条件处理人缺少 then 定义"));
                }
            }
            if (n.getButtons() != null) {
                n.getButtons().forEach(b -> {
                    if (!ALLOWED_BUTTONS.contains(b)) {
                        issues.add(Map.of("level", "ERROR", "item",
                                "节点【" + n.getName() + "】按钮不合法: " + b));
                    }
                });
            }
        }
        return issues;
    }

    // ════════════════ 内部工具 ════════════════
    public ProcessModel parseModel(ProcessDefinition def) {
        return JsonUtil.fromJson(def.getContent(), ProcessModel.class);
    }

    public void writeLog(ProcessInstance instance, String nodeKey, String nodeName,
                         String action, String operatorId, String targetId, String opinion) {
        InstanceLog entry = new InstanceLog();
        entry.setInstanceId(instance.getId());
        entry.setNodeKey(nodeKey);
        entry.setNodeName(nodeName);
        entry.setAction(action);
        entry.setOperatorId(operatorId);
        entry.setTargetId(targetId);
        entry.setOpinion(opinion);
        entry.setCreatedAt(LocalDateTime.now());
        logMapper.insert(entry);
    }

    void voidPendingOfNode(ProcessInstance instance, String nodeKey) {
        voidPendingOfNode(instance, nodeKey, null);
    }

    void voidPendingOfNode(ProcessInstance instance, String nodeKey, String exceptTaskId) {
        List<Task> pendings = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instance.getId())
                .eq(Task::getNodeKey, nodeKey)
                .eq(Task::getStatus, "PENDING"));
        pendings.stream().filter(t -> !t.getId().equals(exceptTaskId)).forEach(t -> {
            t.setStatus("VOIDED");
            t.setFinishedAt(LocalDateTime.now());
            taskMapper.updateById(t);
            publisher.todoCancelled(t.getId(), t.getAssigneeId());
        });
    }

    void checkInstanceRunning(ProcessInstance instance) {
        if (!"RUNNING".equals(instance.getStatus())) {
            throw new BizException(ErrorCode.W_INSTANCE_FINISHED);
        }
    }

    void checkButtonAllowed(Task task, String action) {
        List<String> buttons = task.getButtons() == null ? List.of()
                : JsonUtil.fromJson(task.getButtons(), new TypeReference<List<String>>() {
                });
        if (!buttons.contains(action)) {
            throw new BizException(ErrorCode.W_BUTTON_NOT_ALLOWED,
                    "当前任务不可执行操作: " + action);
        }
    }

    void requireAssignee(Task task, String operatorId) {
        if (!task.getAssigneeId().equals(operatorId)) {
            throw new BizException(ErrorCode.W_TASK_NOT_FOUND, "任务不存在或非当前处理人");
        }
    }

    Task requireTask(String taskId) {
        Task t = taskMapper.selectById(taskId);
        if (t == null) throw new BizException(ErrorCode.W_TASK_NOT_FOUND);
        return t;
    }

    ProcessInstance requireInstance(String instanceId) {
        ProcessInstance i = instanceMapper.selectById(instanceId);
        if (i == null) throw new BizException(ErrorCode.NOT_FOUND, "流程实例不存在");
        return i;
    }

    ProcessDefinition requireDefinition(Long id) {
        ProcessDefinition d = definitionMapper.selectById(id);
        if (d == null) throw new BizException(ErrorCode.NOT_FOUND, "流程定义不存在");
        return d;
    }

    void notifyInitiator(ProcessInstance instance, String text) {
        publisher.sendMessage("approve_result", Map.of(
                "empId", instance.getInitiatorId(),
                "title", instance.getTitle(),
                "message", text,
                "instanceId", instance.getId()
        ));
    }

    List<String> userRoles(String empId) {
        try {
            return cn.dev33.satoken.stp.StpUtil.getRoleList(empId);
        } catch (Exception e) {
            return List.of();
        }
    }

    public String newId(String prefix) {
        long seq = SEQ.incrementAndGet();
        long time = System.currentTimeMillis() % 1_000_000_000_000L;
        return prefix + String.format("%012d%06d", time, seq % 1_000_000);
    }
}
