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
import com.mfp.wf.engine.FormRuleEvaluator;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.engine.model.ProcessModel.FieldPermDef;
import com.mfp.wf.entity.*;
import com.mfp.wf.kafka.WfEventPublisher;
import com.mfp.wf.mapper.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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
            List.of("SUBMIT", "AGREE", "REJECT", "RETURN", "TRANSFER", "RECALL", "TERMINATE", "SAVE", "URGE");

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
    private final ProcessAttachmentMapper attachmentMapper;
    private final WfFileMapper fileMapper;
    private final PlatformTransactionManager transactionManager;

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
        instance.setFormId(def.getFormId());
        instance.setBizType(bizType);
        instance.setBizId(bizId);
        instance.setTitle(title);
        instance.setInitiatorId(initiatorId);
        instance.setStatus("RUNNING");
        instance.setCurrentNode(model.getNodes().get(0).getKey());
        // V1.2 后端必填复核（发起链路）：schema 取实例快照的表单版本，键集由 FieldPermissionEvaluator 计算。
        // 先校验再落库：子流程在主流程事务内启动，校验失败时不得留下实例行。
        enforceRequiredOnStart(instance, def, model.getNodes().get(0), formData, initiatorId);
        instanceMapper.insert(instance);

        FormData fd = saveFormData(null, instance.getId(), null, instance.getFormId(), formData, initiatorId);
        instance.setFormDataId(fd.getId());
        instanceMapper.updateById(instance);

        // 发起节点附件同步：表单已落库且实例 formDataId 已更新，按发起节点 schema 写入流程附件表。
        // 置于问卷分支之前，问卷形态发起人提交的附件同样落到 (实例, 发起节点, 字段) 关联上。
        syncNodeAttachments(instance, def, model.getNodes().get(0).getKey(), parseData(fd), initiatorId);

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

        enterNode(instance, def, model, next, data, depth);
    }

    /** 进入节点后的分派：办结 / 继续推进 / 抄送 / 自动节点 / 生成待办 */
    private void enterNode(ProcessInstance instance, ProcessDefinition def, ProcessModel model,
                           ProcessModel.NodeDef node, Map<String, Object> data, int depth) {
        switch (node.getType()) {
            case "END" -> complete(instance, def, data);
            case "EXCLUSIVE_GATEWAY" -> advance(instance, def, model, data, node.getKey(), depth + 1);
            case "PARALLEL_GATEWAY" -> {
                // 简化实现：并行分支顺序展开（各分支节点任务均生成；汇合语义待后续版本）
                for (ProcessModel.FlowDef f : model.flowsFrom(node.getKey())) {
                    advance(instance, def, model, data, f.getTo(), depth + 1);
                }
            }
            case "CC" -> {
                List<String> ccs = assigneeResolver.resolve(node.getAssignee(),
                        new AssigneeResolver.ResolveContext(instance.getInitiatorId(), data));
                for (String cc : ccs) {
                    writeLog(instance, node.getKey(), node.getName(), "CC", instance.getInitiatorId(), cc, null);
                }
                advance(instance, def, model, data, node.getKey(), depth + 1);
            }
            case "SERVICE" -> {
                // 系统自动节点：本期记录日志后继续推进（预留业务执行器扩展点）
                writeLog(instance, node.getKey(), node.getName(), "SERVICE", "system", null, "自动执行");
                advance(instance, def, model, data, node.getKey(), depth + 1);
            }
            case "APPROVAL", "HANDLE" -> {
                if (Boolean.FALSE.equals(node.getTodo())) {
                    // 节点配置不生成待办 → 自动通过
                    writeLog(instance, node.getKey(), node.getName(), "SERVICE", "system", null, "免审节点自动通过");
                    advance(instance, def, model, data, node.getKey(), depth + 1);
                    return;
                }
                createTasksAtNode(instance, def, model, node, data);
            }
            default -> throw new BizException(ErrorCode.W_DEF_INVALID, "不支持的节点类型: " + node.getType());
        }
    }

    /**
     * 回到指定节点重新处理（驳回兜底 / 退回 / 撤回共用，FR-WF-11「取回任务」「退回到指定节点」）。
     * 任务节点：在该节点本身重建待办 —— 退回到「提交申请」就是发起人重新拿到任务；
     * 开始节点等非任务节点：沿其出线重新进入。
     */
    void reenterNode(ProcessInstance instance, ProcessDefinition def, ProcessModel model,
                     String nodeKey, Map<String, Object> data) {
        ProcessModel.NodeDef node = nodeKey == null ? null : model.node(nodeKey);
        boolean taskNode = node != null
                && ("APPROVAL".equals(node.getType()) || "HANDLE".equals(node.getType()));
        if (!taskNode) {
            advance(instance, def, model, data, nodeKey, 0);
            return;
        }
        instance.setPrevNode(instance.getCurrentNode());
        instance.setCurrentNode(node.getKey());
        instanceMapper.updateById(instance);
        if (Boolean.FALSE.equals(node.getTodo())) {
            writeLog(instance, node.getKey(), node.getName(), "SERVICE", "system", null, "免审节点自动通过");
            advance(instance, def, model, data, node.getKey(), 0);
            return;
        }
        createTasksAtNode(instance, def, model, node, data);
    }

    /** 退回目标：指定节点 > 上一节点 > 开始节点 */
    private String returnTarget(ProcessInstance instance, String targetNodeId) {
        if (targetNodeId != null && !targetNodeId.isBlank()) return targetNodeId;
        return instance.getPrevNode() == null ? "start" : instance.getPrevNode();
    }

    // ════════════════ 子流程触发（节点同意后按规则创建） ════════════════
    /**
     * 按节点的 subFlow 规则创建子流程实例。
     * INNER：挂到本节点下（记录 parent/root/trigger），导航里显示单号再展开子流程节点；
     * OUTER：独立实例，不挂到本节点。
     * 条件用当前合并表单数据判定；子流程创建失败不影响主流程推进。
     */
    private void createSubFlowIfNeeded(ProcessInstance parent, ProcessDefinition parentDef,
                                       ProcessModel.NodeDef node, Map<String, Object> data,
                                       String operatorId) {
        ProcessModel.SubFlowDef sub = node.getSubFlow();
        if (sub == null || sub.getProcKey() == null || sub.getProcKey().isBlank()) return;
        try {
            String expr = sub.getCondition();
            if (expr != null && !expr.isBlank() && !ConditionEvaluator.eval(expr, data)) return;

            // 找到被调用流程的最新已发布定义
            ProcessDefinition subDef = definitionMapper.selectOne(new LambdaQueryWrapper<ProcessDefinition>()
                    .eq(ProcessDefinition::getProcKey, sub.getProcKey())
                    .eq(ProcessDefinition::getStatus, "PUBLISHED")
                    .orderByDesc(ProcessDefinition::getVersion)
                    .last("LIMIT 1"));
            if (subDef == null) {
                log.warn("子流程定义不存在或未发布: {}", sub.getProcKey());
                return;
            }
            // 防重复：同一父实例 + 触发节点 + 子流程定义只创建一个
            long exists = instanceMapper.selectCount(new LambdaQueryWrapper<ProcessInstance>()
                    .eq(ProcessInstance::getParentInstanceId, parent.getId())
                    .eq(ProcessInstance::getTriggerNodeKey, node.getKey())
                    .eq(ProcessInstance::getDefinitionId, subDef.getId()));
            if (exists > 0) return;

            String mode = sub.getMode() == null ? "INNER" : sub.getMode();
            boolean inner = "INNER".equalsIgnoreCase(mode);
            Map<String, Object> subData = data == null ? new LinkedHashMap<>() : new LinkedHashMap<>(data);
            String childTitle = parent.getTitle() + " · 子流程(" + node.getName() + ")";
            // 子流程在嵌套事务（保存点）里启动：失败只回滚子流程自己的实例/表单/待办，既不留下孤儿实例，
            // 也不影响主流程推进。同类自调用不经过 @Transactional 代理，所以显式使用事务模板。
            ProcessInstance child = nestedTransaction().execute(status ->
                    startInstance(subDef, parent.getBizType(), parent.getId(), childTitle, subData, operatorId, null));
            if (inner) {
                child.setParentInstanceId(parent.getId());
                child.setRootInstanceId(parent.getRootInstanceId() == null
                        ? parent.getId() : parent.getRootInstanceId());
                child.setTriggerNodeKey(node.getKey());
                instanceMapper.updateById(child);
            }
            writeLog(parent, node.getKey(), node.getName(), "SUBFLOW", operatorId, child.getId(),
                    (inner ? "内接" : "外接") + "子流程 " + child.getId());
        } catch (Exception e) {
            // 子流程失败不影响主流程推进
            log.warn("创建子流程失败（已跳过）: parent={}, node={}, sub={}",
                    parent.getId(), node.getKey(), sub.getProcKey(), e);
        }
    }

    /** 嵌套事务（保存点）：子流程失败时只撤销保存点之后的写入 */
    private TransactionTemplate nestedTransaction() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        return template;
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
                Map<String, Object> saved = mergeFormData(instance, def, node, formData, operatorId, task);
                // 附件关联同步（草稿也记，保存后详情页附件列表即可见）
                syncNodeAttachments(instance, def, node == null ? null : node.getKey(), saved, operatorId);
                writeLog(instance, node.getKey(), node.getName(), "SAVE", operatorId, null, "保存草稿");
                return task;
            }
            case "AGREE" -> {
                // 同意才强制必填；SAVE / saveDraft 沿用默认 false，草稿允许不完整
                Map<String, Object> merged = mergeFormData(instance, def, node, formData, operatorId, task, true);
                // 附件关联同步：先清 (实例,nodeKey,fieldKey) 旧关联再写入本次提交（驳回重传整体替换）
                syncNodeAttachments(instance, def, node == null ? null : node.getKey(), merged, operatorId);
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
                    // 节点同意后按配置触发子流程（推进前判定；失败不影响主流程推进）
                    createSubFlowIfNeeded(instance, def, node, merged, operatorId);
                    // __action 仅用于本次条件选边：用推进专用副本，避免污染已落库的表单数据
                Map<String, Object> dataWithAction = new LinkedHashMap<>(merged);
                dataWithAction.put("__action", "AGREE");
                    advance(instance, def, model, dataWithAction, node.getKey(), 0);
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
                voidPendingOfNode(instance, task.getNodeKey());
                // __action 仅用于本次条件选边：用推进专用副本，避免污染已落库的表单数据
                Map<String, Object> dataWithAction = new LinkedHashMap<>(currentData(instance));
                dataWithAction.put("__action", "REJECT");
                // 若当前节点配置了带 __action 的出边（如 __action == "REJECT"），按条件路由到驳回分支
                boolean hasActionFlow = model.flowsFrom(node.getKey()).stream()
                        .anyMatch(f -> f.getCondition() != null && f.getCondition().contains("__action"));
                if (hasActionFlow) {
                    // 条件路由语义：走分支线，不发送"被驳回"的退回提示
                    advance(instance, def, model, dataWithAction, node.getKey(), 0);
                } else {
                    // 兼容兜底：未配置动作条件线时退回（指定节点 > 上一节点 > 开始节点）
                    reenterNode(instance, def, model, returnTarget(instance, targetNodeId), currentData(instance));
                    notifyInitiator(instance, "你的流程单【" + instance.getTitle() + "】被驳回：" + (opinion == null ? "" : opinion));
                }
                return task;
            }
            case "RETURN" -> {
                // 显式退回：不受 __action 条件线影响，始终退回（指定节点 > 上一节点 > 开始节点）
                task.setStatus("REJECTED");
                task.setOpinion(opinion);
                task.setFinishedAt(LocalDateTime.now());
                taskMapper.updateById(task);
                writeLog(instance, node.getKey(), node.getName(), "RETURN", operatorId, null,
                        opinion == null ? "退回" : opinion);
                voidPendingOfNode(instance, task.getNodeKey());
                reenterNode(instance, def, model, returnTarget(instance, targetNodeId), currentData(instance));
                notifyInitiator(instance, "你的流程单【" + instance.getTitle() + "】被退回：" + (opinion == null ? "" : opinion));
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
        Map<String, Object> saved = mergeFormData(instance, def, node, formData, operatorId, task);
        // 附件关联同步（草稿也记，保存后详情页附件列表即可见）
        syncNodeAttachments(instance, def, node == null ? null : node.getKey(), saved, operatorId);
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
    /** 撤回：下一节点尚未处理时，发起人或上一处理人取回任务（FR-WF-11） */
    @Transactional
    public void recall(String instanceId, String operatorId) {
        ProcessInstance instance = requireInstance(instanceId);
        checkInstanceRunning(instance);
        List<Task> pendings = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instanceId).eq(Task::getStatus, "PENDING"));
        if (pendings.isEmpty() || actedAtCurrentNode(instance, pendings)) {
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
        // 取回任务：待办回到上一节点本身（发起人的提交节点，发起人才能修改后重提）
        reenterNode(instance, def, model, backTo, currentData(instance));
    }

    /** 当前节点上、与仍在等待的任务同一轮创建的任务里，是否已有处理人操作过（如会签中有人已同意） */
    private boolean actedAtCurrentNode(ProcessInstance instance, List<Task> pendings) {
        LocalDateTime roundStart = pendings.stream().map(Task::getCreatedAt).filter(Objects::nonNull)
                .min(LocalDateTime::compareTo).orElse(null);
        return taskMapper.selectCount(new LambdaQueryWrapper<Task>()
                .eq(Task::getInstanceId, instance.getId())
                .eq(Task::getNodeKey, instance.getCurrentNode())
                .notIn(Task::getStatus, List.of("PENDING", "VOIDED", "RECALLED"))
                .ge(roundStart != null, Task::getCreatedAt, roundStart)) > 0;
    }

    /** 撤单（终止实例，FR-WF-11）：全部待办作废并通知 */
    @Transactional
    public void terminate(String instanceId, String operatorId, String reason) {
        ProcessInstance instance = requireInstance(instanceId);
        checkInstanceRunning(instance);
        boolean allowed = operatorId.equals(instance.getInitiatorId()) || isProcessAdmin(operatorId);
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
        // 只有与单据相关的人（发起人/处理人/管理员）能催办，否则任何人都能给处理人群发催办
        checkInstanceVisible(instance, operatorId);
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
        if (!instanceVisibleTo(instance, viewerId)) {
            throw new BizException(ErrorCode.A_NO_PERMISSION, "无权查看该流程单");
        }
    }

    /** 流程级可见性：发起人 / 当前或历史处理人 / 流程管理员 / 本问卷的填写人 */
    public boolean instanceVisibleTo(ProcessInstance instance, String viewerId) {
        if (viewerId.equals(instance.getInitiatorId())) return true;
        UserRelation rel = relationOf(instance, viewerId);
        if (rel.currentAssignee() || rel.historicalAssignee()) return true;
        if (isProcessAdmin(viewerId)) return true;
        // 问卷填写人可见自己的问卷
        if ("SURVEY".equals(instance.getBizType())) {
            long n = surveyTargetMapper.selectCount(new LambdaQueryWrapper<SurveyTarget>()
                    .eq(SurveyTarget::getInstanceId, instance.getId())
                    .eq(SurveyTarget::getEmpId, viewerId));
            if (n > 0) return true;
        }
        return false;
    }

    /** 流程管理员：WF_ADMIN 或 SYS_ADMIN */
    public boolean isProcessAdmin(String empId) {
        List<String> roles = userRoles(empId);
        return roles.contains("WF_ADMIN") || roles.contains("SYS_ADMIN");
    }

    /**
     * 附件可见性（FR-WF-12 在附件上的延伸）：流程级可见，且附件字段对查看者可见。
     * 与详情页表单裁剪同口径：附件提交节点的策略、查看者当前所在节点的策略都必须放行，
     * 任一节点对该用户隐藏该字段，附件就不可见。
     * 文件接口（元信息/下载）与实例详情的附件列表都以它为准，避免按 fileId 绕过字段级权限取件。
     */
    public boolean canViewAttachment(String instanceId, String nodeKey, String fieldKey, String viewerId) {
        if (instanceId == null || viewerId == null || viewerId.isBlank()) return false;
        ProcessInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null || !instanceVisibleTo(instance, viewerId)) return false;
        ProcessDefinition def = instance.getDefinitionId() == null ? null
                : definitionMapper.selectById(instance.getDefinitionId());
        ProcessModel model = def == null || def.getContent() == null ? null : parseModel(def);
        UserRelation rel = relationOf(instance, viewerId);
        return fieldVisibleAt(model, nodeKey, fieldKey, rel)
                && fieldVisibleAt(model, instance.getCurrentNode(), fieldKey, rel);
    }

    /** 指定节点上该字段对查看者是否可见；节点未配置字段权限时视为对所有人可见 */
    private boolean fieldVisibleAt(ProcessModel model, String nodeKey, String fieldKey, UserRelation rel) {
        ProcessModel.NodeDef node = model == null || nodeKey == null ? null : model.node(nodeKey);
        FieldPermDef perm = node == null || node.getFieldPerm() == null ? null : node.getFieldPerm().get(fieldKey);
        return FieldPermissionEvaluator.canView(perm, rel);
    }

    /** 按当前用户视角裁剪表单数据（读取/导出路径） */
    public Map<String, Object> viewData(ProcessInstance instance, ProcessModel.NodeDef node,
                                        Map<String, Object> data, String viewerId) {
        UserRelation rel = relationOf(instance, viewerId);
        return FieldPermissionEvaluator.filterForView(
                node == null ? null : node.getFieldPerm(), data, rel);
    }

    /** 写入路径：仅接受有权编辑字段（默认不强制必填，保护草稿等既有调用方） */
    Map<String, Object> mergeFormData(ProcessInstance instance, ProcessDefinition def,
                                      ProcessModel.NodeDef node, Map<String, Object> incoming,
                                      String operatorId, Task task) {
        return mergeFormData(instance, def, node, incoming, operatorId, task, false);
    }

    /** 写入路径：先 filterForEdit（权限红线），再合并候选值，可选执行必填复核，通过后才落库 */
    Map<String, Object> mergeFormData(ProcessInstance instance, ProcessDefinition def,
                                      ProcessModel.NodeDef node, Map<String, Object> incoming,
                                      String operatorId, Task task, boolean enforceRequired) {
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
        // 必填看「合并后」的值，兼容分节点补填
        current.putAll(allowed);

        Long formId = formIdOf(instance, def);
        if (enforceRequired) {
            Map<String, Object> schema = schemaFor(def, node, formId);
            if (!schema.isEmpty()) {
                FormRuleEvaluator.verifyRequired(schema, current,
                        visibleKeysOf(node, schema, rel), editableKeysOf(node, schema, rel));
            }
        }

        if (fd == null) {
            fd = saveFormData(formId, instance.getId(), task == null ? null : task.getId(),
                    formId, current, operatorId);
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

    // ════════════════ 流程附件关联（表单 ATTACHMENT 字段 → wf_process_attachment） ════════════════

    /**
     * 提交/同意/保存表单数据后，把本次表单里 ATTACHMENT 字段引用的文件写入 wf_process_attachment。
     *
     * 驳回重传语义：写入前先删除 (instanceId, nodeKey, fieldKey) 下的旧关联记录，
     * 因此「删掉旧附件再重新上传」「在旧基础上追加新附件」两种诉求都成立
     * （追加 = 数组里多几个 fileId）。wf_file 本身不删，可能被其它引用使用。
     *
     * @param instance    流程实例
     * @param def         流程定义（取实例快照表单 id）
     * @param nodeKey     提交节点 key
     * @param formData    已合并落库的表单数据
     * @param operatorId  操作人（上传人）
     */
    void syncNodeAttachments(ProcessInstance instance, ProcessDefinition def, String nodeKey,
                             Map<String, Object> formData, String operatorId) {
        if (instance == null || formData == null || formData.isEmpty()) return;
        if (nodeKey == null) nodeKey = "";
        Long formId = formIdOf(instance, def);
        FormDefinition form = formId == null ? null : formMapper.selectById(formId);
        if (form == null || form.getSchemaJson() == null) return;
        String instanceId = instance.getId();
        Map<String, Object> schema = FormRuleEvaluator.parseSchema(form.getSchemaJson());
        for (Map<String, Object> field : FormRuleEvaluator.fieldsOf(schema)) {
            if (!"ATTACHMENT".equals(FormRuleEvaluator.fieldType(field))) continue;
            String fieldKey = field.get("key") == null ? null : String.valueOf(field.get("key"));
            if (fieldKey == null || fieldKey.isBlank()) continue;
            if (!formData.containsKey(fieldKey)) continue;   // 本次提交未涉及该字段

            List<Long> fileIds = existingFileIds(parseFileIds(formData.get(fieldKey)));
            // 1) 清掉该 (实例, 节点, 字段) 下的旧关联 —— 驳回后重新提交即整体替换
            attachmentMapper.delete(new LambdaQueryWrapper<ProcessAttachment>()
                    .eq(ProcessAttachment::getInstanceId, instanceId)
                    .eq(ProcessAttachment::getNodeKey, nodeKey)
                    .eq(ProcessAttachment::getFieldKey, fieldKey));
            // 2) 写入本次提交的附件
            for (Long fileId : fileIds) {
                ProcessAttachment a = new ProcessAttachment();
                a.setInstanceId(instanceId);
                a.setNodeKey(nodeKey);
                a.setFieldKey(fieldKey);
                a.setFileId(fileId);
                a.setUploaderId(operatorId);
                a.setUploadedAt(LocalDateTime.now());
                attachmentMapper.insert(a);
            }
        }
    }

    /** 表单值可能还带着已删除文件的 id（管理员删过附件、旧数据未清）：只登记仍存在的文件，避免悬空关联 */
    List<Long> existingFileIds(List<Long> fileIds) {
        if (fileIds.isEmpty()) return fileIds;
        Set<Long> existing = new HashSet<>();
        for (WfFile f : fileMapper.selectBatchIds(fileIds)) existing.add(f.getId());
        return fileIds.stream().filter(existing::contains).toList();
    }

    /**
     * 表单值 → 文件 id 列表（健壮解析）：
     * 兼容 [12, 15] / ["12","15"] / "12,15" / "12" / 12 / [{fileId:12}] / {fileId:12}。
     * 无法解析为数字的项直接忽略（不阻断提交）。
     */
    List<Long> parseFileIds(Object raw) {
        List<Long> result = new ArrayList<>();
        if (raw == null) return result;
        if (raw instanceof Collection<?> coll) {
            for (Object item : coll) addFileId(result, item);
        } else {
            addFileId(result, raw);
        }
        return result;
    }

    /** 单项解析：数字/数字字符串/逗号串/含 fileId（或 id）字段的 Map */
    private void addFileId(List<Long> sink, Object item) {
        if (item == null) return;
        if (item instanceof Collection<?> coll) {
            coll.forEach(o -> addFileId(sink, o));
            return;
        }
        if (item instanceof Map<?, ?> map) {
            Object fid = map.containsKey("fileId") ? map.get("fileId") : map.get("id");
            if (fid instanceof Number n) sink.add(n.longValue());
            else if (fid != null) addFileId(sink, String.valueOf(fid));
            return;
        }
        if (item instanceof Number n) {
            sink.add(n.longValue());
            return;
        }
        String s = String.valueOf(item).trim();
        if (s.isEmpty()) return;
        if (s.contains(",")) {
            for (String part : s.split(",")) addFileId(sink, part);
            return;
        }
        try {
            sink.add(Long.valueOf(s));
        } catch (NumberFormatException ignored) {
            // 非法项忽略（保持提交不失败）
        }
    }

    // ── V1.2 必填复核的 schema 与键集（全部通过调用既有 evaluator 获得，evaluator 零改动） ──
    /** 节点绑定表单优先（与 TaskDetail 渲染一致），否则用流程主表单 */
    private Map<String, Object> schemaFor(ProcessDefinition def, ProcessModel.NodeDef node, Long formId) {
        if (node != null && node.getFormKey() != null && !node.getFormKey().isBlank()) {
            FormDefinition bound = formMapper.selectOne(new LambdaQueryWrapper<FormDefinition>()
                    .eq(FormDefinition::getFormKey, node.getFormKey())
                    .orderByDesc(FormDefinition::getVersion)
                    .last("LIMIT 1"));
            if (bound != null && bound.getSchemaJson() != null) {
                return FormRuleEvaluator.parseSchema(bound.getSchemaJson());
            }
        }
        if (formId != null) {
            FormDefinition form = formMapper.selectById(formId);
            if (form != null && form.getSchemaJson() != null) {
                return FormRuleEvaluator.parseSchema(form.getSchemaJson());
            }
        }
        return Map.of();
    }

    /** 实例发起时快照的表单版本优先；历史实例无快照时回退到流程定义当前绑定 */
    Long formIdOf(ProcessInstance instance, ProcessDefinition def) {
        if (instance != null && instance.getFormId() != null) return instance.getFormId();
        return def == null ? null : def.getFormId();
    }

    /** 值无关的 key 种子：evaluator 只按 key 迭代 */
    private Map<String, Object> seedOf(Map<String, Object> schema) {
        Map<String, Object> seed = new LinkedHashMap<>();
        for (String key : FormRuleEvaluator.fieldKeys(schema)) seed.put(key, null);
        return seed;
    }

    private Set<String> visibleKeysOf(ProcessModel.NodeDef node, Map<String, Object> schema, UserRelation rel) {
        Map<String, FieldPermDef> perms = node == null ? null : node.getFieldPerm();
        return FieldPermissionEvaluator.filterForView(perms, seedOf(schema), rel).keySet();
    }

    private Set<String> editableKeysOf(ProcessModel.NodeDef node, Map<String, Object> schema, UserRelation rel) {
        Map<String, FieldPermDef> perms = node == null ? null : node.getFieldPerm();
        return FieldPermissionEvaluator.filterForEdit(perms, seedOf(schema), rel, null).keySet();
    }

    /** 发起节点必填复核：无表单或旧 schema 时直接放行 */
    private void enforceRequiredOnStart(ProcessInstance instance, ProcessDefinition def,
                                        ProcessModel.NodeDef node, Map<String, Object> formData,
                                        String operatorId) {
        Map<String, Object> schema = schemaFor(def, node, formIdOf(instance, def));
        if (schema.isEmpty()) return;
        UserRelation rel = relationOf(instance, operatorId);
        FormRuleEvaluator.verifyRequired(schema, formData == null ? Map.of() : formData,
                visibleKeysOf(node, schema, rel), editableKeysOf(node, schema, rel));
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

    /** 发布校验：连通性/节点配置完整/表达式可解析/按钮合法 + 唯一性/环/孤立/网关条件/重复连线（FR-WF-02） */
    public List<Map<String, Object>> validateDefinition(ProcessModel model) {
        List<Map<String, Object>> issues = new ArrayList<>();
        if (model.getNodes() == null || model.getNodes().isEmpty()) {
            issues.add(Map.of("level", "ERROR", "item", "定义无节点"));
            return issues;
        }
        List<ProcessModel.NodeDef> nodes = model.getNodes();
        List<ProcessModel.FlowDef> flows = model.getFlows() == null ? List.of() : model.getFlows();

        Map<String, ProcessModel.NodeDef> nodeByKey = new LinkedHashMap<>();
        Set<String> keys = new LinkedHashSet<>();
        nodes.forEach(n -> {
            if (n.getKey() != null) {
                keys.add(n.getKey());
                nodeByKey.putIfAbsent(n.getKey(), n);
            }
        });

        long startCount = nodes.stream().filter(n -> "START".equals(n.getType())).count();
        long endCount = nodes.stream().filter(n -> "END".equals(n.getType())).count();
        if (startCount == 0) issues.add(error("缺少开始节点"));
        if (startCount > 1) issues.add(error("存在多个开始节点"));
        if (endCount == 0) issues.add(error("缺少结束节点"));
        if (endCount > 1) issues.add(error("存在多个结束节点"));

        // 出边/入边统计 + 重复连线检测
        Map<String, List<ProcessModel.FlowDef>> outEdges = new LinkedHashMap<>();
        Set<String> seenPairs = new HashSet<>();
        for (ProcessModel.FlowDef f : flows) {
            String from = f.getFrom();
            String to = f.getTo();
            if (from == null || to == null) continue;
            String pair = from + "\u0001" + to;
            if (!seenPairs.add(pair)) {
                issues.add(error("连线 " + from + "→" + to + " 重复"));
            }
            if (keys.contains(from)) {
                outEdges.computeIfAbsent(from, k -> new ArrayList<>()).add(f);
            }
        }

        // 连通性 BFS（从真实的 START 节点出发，避免 START 非首节点时误报不可达）
        if (!flows.isEmpty()) {
            String startKey = nodes.stream()
                    .filter(n -> "START".equals(n.getType()))
                    .map(ProcessModel.NodeDef::getKey)
                    .filter(keys::contains)
                    .findFirst()
                    .orElse(nodes.get(0).getKey());
            if (startKey != null && keys.contains(startKey)) {
                Set<String> reached = new LinkedHashSet<>(Set.of(startKey));
                Deque<String> queue = new ArrayDeque<>(List.of(startKey));
                while (!queue.isEmpty()) {
                    String cur = queue.poll();
                    for (ProcessModel.FlowDef f : outEdges.getOrDefault(cur, List.of())) {
                        if (keys.contains(f.getTo()) && reached.add(f.getTo())) queue.add(f.getTo());
                    }
                }
                for (ProcessModel.NodeDef n : nodes) {
                    if (!"END".equals(n.getType()) && !reached.contains(n.getKey())) {
                        issues.add(error("节点【" + n.getName() + "】不可达（未连线）"));
                    }
                }
            }
        } else {
            issues.add(error("定义无连线"));
        }

        // 连线引用存在性 + 条件表达式可解析
        for (ProcessModel.FlowDef f : flows) {
            if (!keys.contains(f.getFrom()) || !keys.contains(f.getTo())) {
                issues.add(error("连线 " + f.getFrom() + "→" + f.getTo() + " 引用了不存在的节点"));
            }
            if (f.getCondition() != null && !f.getCondition().trim().isEmpty()) {
                try {
                    ConditionEvaluator.validate(f.getCondition());
                } catch (Exception e) {
                    issues.add(error("连线条件不可解析: " + f.getCondition()));
                }
            }
        }

        // 有向环检测（DFS 三色标记，输出一条完整环路径）
        // 忽略 condition 含 __action 的边：审批"通过/驳回"分支运行时互斥（__action 只取一个值），
        // 这类成对的双向分支不会同时构成真实死循环，不应被误报为环路。
        Map<String, List<ProcessModel.FlowDef>> cycleEdges = new LinkedHashMap<>();
        for (Map.Entry<String, List<ProcessModel.FlowDef>> entry : outEdges.entrySet()) {
            List<ProcessModel.FlowDef> kept = entry.getValue().stream()
                    .filter(f -> f.getCondition() == null || !f.getCondition().contains("__action"))
                    .toList();
            if (!kept.isEmpty()) cycleEdges.put(entry.getKey(), kept);
        }
        List<String> cyclePath = findCycle(keys, cycleEdges);
        if (cyclePath != null) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < cyclePath.size(); i++) {
                if (i > 0) sb.append("→");
                sb.append(displayName(nodeByKey, cyclePath.get(i)));
            }
            issues.add(error("流程存在环路：" + sb));
        }

        for (ProcessModel.NodeDef n : nodes) {
            String name = n.getName();
            // 排他网关多条出边条件完整性
            if ("EXCLUSIVE_GATEWAY".equals(n.getType())) {
                List<ProcessModel.FlowDef> outs = outEdges.getOrDefault(n.getKey(), List.of());
                if (outs.size() > 1) {
                    long conditional = outs.stream()
                            .filter(f -> f.getCondition() != null && !f.getCondition().trim().isEmpty())
                            .count();
                    if (conditional == 0) {
                        issues.add(warn("排他网关【" + name + "】的多条出边均未设置条件"));
                    } else if (conditional < outs.size()) {
                        issues.add(warn("排他网关【" + name + "】存在无条件出边，运行时会作为兜底分支"));
                    }
                }
            }
            if ("APPROVAL".equals(n.getType()) || "HANDLE".equals(n.getType())) {
                if (n.getAssignee() == null || n.getAssignee().getType() == null) {
                    issues.add(error("节点【" + name + "】未配置处理人"));
                } else if ("CONDITION".equals(n.getAssignee().getType()) && n.getAssignee().getThen() == null) {
                    issues.add(error("节点【" + name + "】条件处理人缺少 then 定义"));
                }
            }
            if (n.getButtons() != null) {
                n.getButtons().forEach(b -> {
                    if (!ALLOWED_BUTTONS.contains(b)) {
                        issues.add(error("节点【" + n.getName() + "】按钮不合法: " + b));
                    }
                });
            }
        }
        return issues;
    }

    private Map<String, Object> error(String item) {
        return Map.of("level", "ERROR", "item", item);
    }

    private Map<String, Object> warn(String item) {
        return Map.of("level", "WARN", "item", item);
    }

    private String displayName(Map<String, ProcessModel.NodeDef> nodeByKey, String key) {
        ProcessModel.NodeDef n = nodeByKey.get(key);
        if (n == null || n.getName() == null || n.getName().trim().isEmpty()) return key;
        return n.getName();
    }

    /** DFS 查找一条有向环路径，首尾节点相同；无环返回 null */
    private List<String> findCycle(Set<String> keys, Map<String, List<ProcessModel.FlowDef>> outEdges) {
        Map<String, Integer> color = new HashMap<>();
        Deque<String> stack = new ArrayDeque<>();
        for (String key : keys) {
            if (color.getOrDefault(key, 0) == 0) {
                List<String> found = visitForCycle(key, keys, outEdges, color, stack);
                if (found != null) return found;
            }
        }
        return null;
    }

    private List<String> visitForCycle(String key, Set<String> keys,
                                       Map<String, List<ProcessModel.FlowDef>> outEdges,
                                       Map<String, Integer> color, Deque<String> stack) {
        color.put(key, 1);
        stack.addLast(key);
        for (ProcessModel.FlowDef f : outEdges.getOrDefault(key, List.of())) {
            String to = f.getTo();
            if (!keys.contains(to)) continue;
            int state = color.getOrDefault(to, 0);
            if (state == 1) {
                List<String> path = new ArrayList<>(stack);
                int idx = path.indexOf(to);
                List<String> cycle = idx >= 0 ? new ArrayList<>(path.subList(idx, path.size())) : path;
                cycle.add(to);
                return cycle;
            }
            if (state == 0) {
                List<String> found = visitForCycle(to, keys, outEdges, color, stack);
                if (found != null) return found;
            }
        }
        stack.removeLast();
        color.put(key, 2);
        return null;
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
