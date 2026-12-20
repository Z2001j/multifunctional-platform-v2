package com.mfp.wf.service;

import cn.dev33.satoken.stp.StpUtil;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.json.JsonUtil;
import com.mfp.wf.engine.AssigneeResolver;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.engine.model.ProcessModel.AssigneeDef;
import com.mfp.wf.engine.model.ProcessModel.FieldPermDef;
import com.mfp.wf.entity.FormData;
import com.mfp.wf.entity.FormDefinition;
import com.mfp.wf.entity.ProcessAttachment;
import com.mfp.wf.entity.ProcessDefinition;
import com.mfp.wf.entity.ProcessInstance;
import com.mfp.wf.entity.Task;
import com.mfp.wf.entity.WfFile;
import com.mfp.wf.kafka.WfEventPublisher;
import com.mfp.wf.mapper.FormDataMapper;
import com.mfp.wf.mapper.FormDefinitionMapper;
import com.mfp.wf.mapper.InstanceLogMapper;
import com.mfp.wf.mapper.MetaBindingMapper;
import com.mfp.wf.mapper.MetaSyncLogMapper;
import com.mfp.wf.mapper.ProcessAttachmentMapper;
import com.mfp.wf.mapper.ProcessDefinitionMapper;
import com.mfp.wf.mapper.ProcessInstanceMapper;
import com.mfp.wf.mapper.SurveyTargetMapper;
import com.mfp.wf.mapper.TaskMapper;
import com.mfp.wf.mapper.WfFileMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 流程引擎单测（FR-WF-11 审批动作 / FR-WF-02 发布校验 / FR-WF-03 发起与子流程 / FR-WF-12 字段级权限）。
 * 纯 Mockito：Mapper、处理人解析、事件发布、事务管理器全部打桩，不起 Spring 容器。
 */
class WorkflowEngineTest {

    private ProcessDefinitionMapper definitionMapper;
    private FormDefinitionMapper formMapper;
    private ProcessInstanceMapper instanceMapper;
    private TaskMapper taskMapper;
    private InstanceLogMapper logMapper;
    private FormDataMapper formDataMapper;
    private MetaBindingMapper bindingMapper;
    private MetaSyncLogMapper syncLogMapper;
    private SurveyTargetMapper surveyTargetMapper;
    private ProcessAttachmentMapper attachmentMapper;
    private WfFileMapper fileMapper;
    private AssigneeResolver assigneeResolver;
    private WfEventPublisher publisher;
    private PlatformTransactionManager txManager;
    private TransactionStatus txStatus;
    private WorkflowEngine engine;
    private MockedStatic<StpUtil> stp;

    private ProcessInstance instance;
    private Task task;

    @BeforeEach
    void setUp() {
        definitionMapper = mock(ProcessDefinitionMapper.class);
        formMapper = mock(FormDefinitionMapper.class);
        instanceMapper = mock(ProcessInstanceMapper.class);
        taskMapper = mock(TaskMapper.class);
        logMapper = mock(InstanceLogMapper.class);
        formDataMapper = mock(FormDataMapper.class);
        bindingMapper = mock(MetaBindingMapper.class);
        syncLogMapper = mock(MetaSyncLogMapper.class);
        surveyTargetMapper = mock(SurveyTargetMapper.class);
        attachmentMapper = mock(ProcessAttachmentMapper.class);
        fileMapper = mock(WfFileMapper.class);
        assigneeResolver = mock(AssigneeResolver.class);
        publisher = mock(WfEventPublisher.class);
        txManager = mock(PlatformTransactionManager.class);
        txStatus = mock(TransactionStatus.class);
        when(txManager.getTransaction(any())).thenReturn(txStatus);
        when(assigneeResolver.resolve(any(), any())).thenReturn(List.of("u2"));
        engine = new WorkflowEngine(definitionMapper, formMapper, instanceMapper, taskMapper, logMapper,
                formDataMapper, bindingMapper, syncLogMapper, surveyTargetMapper, assigneeResolver,
                publisher, mock(com.mfp.common.web.AuditPublisher.class), attachmentMapper, fileMapper, txManager);
        stp = mockStatic(StpUtil.class);
        stp.when(() -> StpUtil.getRoleList(anyString())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        stp.close();
    }

    // ───────── 审批动作与 __action 分支（FR-WF-11） ─────────

    @Test
    void agree_routesThroughActionBranch_andActionNotPersisted() {
        stubRunningAt(approvalDef(), "approve");

        engine.completeTask("TK1", "AGREE", "同意", null, null, null, "u2");

        assertEquals("COMPLETED", instance.getStatus());
        assertEquals("AGREED", task.getStatus());
        ArgumentCaptor<FormData> saved = ArgumentCaptor.forClass(FormData.class);
        verify(formDataMapper).updateById(saved.capture());
        assertFalse(saved.getValue().getData().contains("__action"), "__action 只用于选边，不得落库");
    }

    @Test
    void reject_routesThroughActionBranch_withoutNotify() {
        stubRunningAt(approvalDef(), "approve");

        engine.completeTask("TK1", "REJECT", "材料不全", null, null, null, "u2");

        assertEquals("REJECTED", task.getStatus());
        assertEquals("fix", instance.getCurrentNode());
        ArgumentCaptor<Task> created = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(created.capture());
        assertEquals("fix", created.getValue().getNodeKey());
        assertEquals("PENDING", created.getValue().getStatus());
        // 走分支线属于条件路由语义，不发"被驳回"通知（那是退回语义）
        verify(publisher, never()).sendMessage(any(), any());
    }

    @Test
    void reject_toStart_reentersFromStart_andNotifiesInitiator() {
        stubRunningAt(linearDef(), "approve");

        // 页面默认目标就是「发起节点」：从开始节点沿出线重新进入
        engine.completeTask("TK1", "REJECT", "退回修改", null, "start", null, "u2");

        assertEquals("approve", instance.getCurrentNode());
        ArgumentCaptor<Task> created = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(created.capture());
        assertEquals("approve", created.getValue().getNodeKey());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> msg = ArgumentCaptor.forClass(Map.class);
        verify(publisher).sendMessage(eq("approve_result"), msg.capture());
        assertTrue(String.valueOf(msg.getValue().get("message")).contains("被驳回"));
    }

    @Test
    void return_ignoresActionBranch_andGoesBackWithNotify() {
        stubRunningAt(approvalDef(), "approve");

        engine.completeTask("TK1", "RETURN", "请补充材料", null, null, null, "u2");

        assertEquals("REJECTED", task.getStatus());
        assertEquals("approve", instance.getCurrentNode());
        ArgumentCaptor<Task> created = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(created.capture());
        assertEquals("approve", created.getValue().getNodeKey());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> msg = ArgumentCaptor.forClass(Map.class);
        verify(publisher).sendMessage(eq("approve_result"), msg.capture());
        assertTrue(String.valueOf(msg.getValue().get("message")).contains("被退回"));
    }

    // ───────── 发布校验（FR-WF-02） ─────────

    @Test
    void validate_realCycle_reportedAsError() {
        ProcessModel m = model(
                List.of(node("start", "START", "发起"), approval("a", "A", "u2"),
                        approval("b", "B", "u2"), node("end", "END", "结束")),
                List.of(flow("start", "a", null), flow("a", "b", null), flow("b", "a", null),
                        flow("b", "end", null)));

        List<Map<String, Object>> issues = engine.validateDefinition(m);

        assertTrue(issues.stream().anyMatch(i -> "ERROR".equals(i.get("level"))
                && String.valueOf(i.get("item")).contains("环路")), String.valueOf(issues));
    }

    @Test
    void validate_actionBranchPair_notTreatedAsCycle() {
        // 驳回线指回上游（如三层驳回回提交）是合法配置：__action 边运行时互斥，不算环
        ProcessModel m = model(
                List.of(node("start", "START", "发起"), approval("approve", "主管审批", "u2"),
                        handle("fix", "修改", "u2"), node("end", "END", "结束")),
                List.of(flow("start", "approve", null),
                        flow("approve", "end", "__action == \"AGREE\""),
                        flow("approve", "fix", "__action == \"REJECT\""),
                        flow("fix", "approve", null)));

        List<Map<String, Object>> issues = engine.validateDefinition(m);

        assertTrue(issues.stream().noneMatch(i -> String.valueOf(i.get("item")).contains("环路")),
                String.valueOf(issues));
    }

    @Test
    void validate_isolatedNodeAndDuplicateEdge_reported() {
        ProcessModel m = model(
                List.of(node("start", "START", "发起"), approval("approve", "主管审批", "u2"),
                        node("end", "END", "结束"), approval("orphan", "孤立节点", "u2")),
                List.of(flow("start", "approve", null), flow("approve", "end", null),
                        flow("approve", "end", null)));

        List<Map<String, Object>> issues = engine.validateDefinition(m);

        assertTrue(issues.stream().anyMatch(i -> String.valueOf(i.get("item")).contains("不可达")));
        assertTrue(issues.stream().anyMatch(i -> String.valueOf(i.get("item")).contains("重复")));
    }

    @Test
    void validate_exclusiveGatewayWithoutConditions_isWarn() {
        ProcessModel m = model(
                List.of(node("start", "START", "发起"), node("gw", "EXCLUSIVE_GATEWAY", "金额判断"),
                        handle("a", "A", "u2"), handle("b", "B", "u2"), node("end", "END", "结束")),
                List.of(flow("start", "gw", null), flow("gw", "a", null), flow("gw", "b", null),
                        flow("a", "end", null), flow("b", "end", null)));

        List<Map<String, Object>> issues = engine.validateDefinition(m);

        assertTrue(issues.stream().anyMatch(i -> "WARN".equals(i.get("level"))
                && String.valueOf(i.get("item")).contains("排他网关")), String.valueOf(issues));
    }

    // ───────── 发起（FR-WF-03） ─────────

    @Test
    void start_requiredFieldMissing_rejectedBeforeInstanceRowInserted() {
        ProcessDefinition d = linearDef();
        d.setFormId(10L);
        when(formMapper.selectById(10L)).thenReturn(
                form("{\"fields\":[{\"key\":\"title\",\"label\":\"标题\",\"type\":\"TEXT\",\"required\":true}]}"));

        BizException e = assertThrows(BizException.class,
                () -> engine.startInstance(d, "MANUAL", null, "必填校验", Map.of(), "u1", null));

        assertEquals(ErrorCode.W_FORM_INVALID.getCode(), e.getCode());
        verify(instanceMapper, never()).insert(any(ProcessInstance.class));
    }

    @Test
    void start_success_createsTaskAtFirstApprovalNode() {
        ProcessInstance started = engine.startInstance(linearDef(), "MANUAL", null, "正常发起",
                Map.of("title", "x"), "u1", null);

        assertEquals("approve", started.getCurrentNode());
        assertEquals("RUNNING", started.getStatus());
        ArgumentCaptor<Task> created = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(created.capture());
        assertEquals("approve", created.getValue().getNodeKey());
        assertEquals("u2", created.getValue().getAssigneeId());
    }

    // ───────── 子流程 ─────────

    @Test
    void subflow_startFailure_rollsBackToSavepoint_andParentContinues() {
        stubRunningAt(subflowDef(null), "approve");
        // 子流程出线条件恒不成立：实例行插入后推进失败
        when(definitionMapper.selectOne(any())).thenReturn(def(2L,
                List.of(node("start", "START", "发起"), node("end", "END", "结束")),
                List.of(flow("start", "end", "1 == 2"))));

        engine.completeTask("TK1", "AGREE", "同意", null, null, null, "u2");

        assertEquals("COMPLETED", instance.getStatus());
        ArgumentCaptor<TransactionDefinition> td = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(txManager).getTransaction(td.capture());
        assertEquals(TransactionDefinition.PROPAGATION_NESTED, td.getValue().getPropagationBehavior());
        verify(txManager).rollback(txStatus);
        verify(txManager, never()).commit(any());
    }

    @Test
    void subflow_conditionNotMet_notCreated() {
        stubRunningAt(subflowDef("1 == 2"), "approve");

        engine.completeTask("TK1", "AGREE", "同意", null, null, null, "u2");

        assertEquals("COMPLETED", instance.getStatus());
        verify(txManager, never()).getTransaction(any());
        verify(definitionMapper, never()).selectOne(any());    }

    // ───────── 附件同步 ─────────

    @Test
    void syncAttachments_replacesRowsOfSameNodeAndField() {
        ProcessDefinition d = linearDef();
        stubRunningAt(d, "approve");
        instance.setFormId(10L);
        when(formMapper.selectById(10L)).thenReturn(form(ATTACHMENT_SCHEMA));
        when(fileMapper.selectBatchIds(any())).thenReturn(List.of(file(1L), file(2L)));

        engine.syncNodeAttachments(instance, d, "approve", Map.of("files", List.of(1L, 2L)), "u2");

        // 驳回重传语义：先清 (实例, 节点, 字段) 旧关联，再写本次提交
        verify(attachmentMapper).delete(any());
        ArgumentCaptor<ProcessAttachment> rows = ArgumentCaptor.forClass(ProcessAttachment.class);
        verify(attachmentMapper, times(2)).insert(rows.capture());
        assertEquals(List.of(1L, 2L), rows.getAllValues().stream().map(ProcessAttachment::getFileId).toList());
        assertEquals("approve", rows.getAllValues().get(0).getNodeKey());
        assertEquals("u2", rows.getAllValues().get(0).getUploaderId());
    }

    @Test
    void syncAttachments_skipsFileIdsNoLongerExisting() {
        ProcessDefinition d = linearDef();
        stubRunningAt(d, "approve");
        instance.setFormId(10L);
        when(formMapper.selectById(10L)).thenReturn(form(ATTACHMENT_SCHEMA));
        when(fileMapper.selectBatchIds(any())).thenReturn(List.of(file(1L)));

        engine.syncNodeAttachments(instance, d, "approve", Map.of("files", List.of(1L, 2L)), "u2");

        // 表单值仍带着已删除文件的 id：不得登记悬空关联
        ArgumentCaptor<ProcessAttachment> rows = ArgumentCaptor.forClass(ProcessAttachment.class);
        verify(attachmentMapper, times(1)).insert(rows.capture());
        assertEquals(1L, rows.getValue().getFileId());
    }

    // ───────── 附件与实例可见性（FR-WF-12 安全红线） ─────────

    @Test
    void attachment_unrelatedUser_notVisible() {
        stubRunningAt(attachmentDef(null), "approve");

        assertFalse(engine.canViewAttachment("PI1", "approve", "files", "u9"));
    }

    @Test
    void attachment_initiator_visibleByDefault() {
        stubRunningAt(attachmentDef(null), "approve");

        assertTrue(engine.canViewAttachment("PI1", "approve", "files", "u1"));
    }

    @Test
    void attachment_fieldHiddenForViewer_notVisibleEvenForInitiator() {
        FieldPermDef perm = new FieldPermDef();
        perm.setView("never");
        perm.setEdit("never");
        stubRunningAt(attachmentDef(perm), "approve");

        assertFalse(engine.canViewAttachment("PI1", "approve", "files", "u1"));
    }

    @Test
    void attachment_roleRule_followsViewerRoles() {
        FieldPermDef perm = new FieldPermDef();
        perm.setView("role:FIN");
        perm.setEdit("never");
        stubRunningAt(attachmentDef(perm), "approve");
        when(taskMapper.selectList(any())).thenReturn(List.of(pendingTask("TK2", "approve", "u2")));
        stp.when(() -> StpUtil.getRoleList("u2")).thenReturn(List.of("FIN"));

        assertTrue(engine.canViewAttachment("PI1", "approve", "files", "u2"));

        when(taskMapper.selectList(any())).thenReturn(List.of(pendingTask("TK3", "approve", "u3")));
        stp.when(() -> StpUtil.getRoleList("u3")).thenReturn(List.of("STAFF"));
        assertFalse(engine.canViewAttachment("PI1", "approve", "files", "u3"));
    }

    @Test
    void attachment_hiddenWhenCurrentNodeHidesFieldForViewer() {
        // files 在提交节点(start)对所有人可见，但查看者当前所在的审批节点对该字段设了不可见
        FieldPermDef hidden = new FieldPermDef();
        hidden.setView("never");
        hidden.setEdit("never");
        ProcessModel.NodeDef start = node("start", "START", "发起");
        ProcessModel.NodeDef approve = approval("approve", "主管审批", "u2");
        approve.setFieldPerm(Map.of("files", hidden));
        ProcessDefinition d = def(1L, List.of(start, approve, node("end", "END", "结束")),
                List.of(flow("start", "approve", null), flow("approve", "end", null)));
        stubRunningAt(d, "approve");

        // 与详情页表单裁剪同口径：当前节点对该用户隐藏的字段，其附件也不可见
        assertFalse(engine.canViewAttachment("PI1", "start", "files", "u1"));
    }

    @Test
    void instanceVisibility_unrelatedDenied_adminAllowed() {
        stubRunningAt(linearDef(), "approve");

        BizException e = assertThrows(BizException.class, () -> engine.checkInstanceVisible(instance, "u9"));
        assertEquals(ErrorCode.A_NO_PERMISSION.getCode(), e.getCode());

        stp.when(() -> StpUtil.getRoleList("u9")).thenReturn(List.of("WF_ADMIN"));
        assertDoesNotThrow(() -> engine.checkInstanceVisible(instance, "u9"));
    }

    @Test
    void processAdmin_trueForWfAdminOrSysAdminOnly() {
        stp.when(() -> StpUtil.getRoleList("wa")).thenReturn(List.of("WF_ADMIN"));
        stp.when(() -> StpUtil.getRoleList("sa")).thenReturn(List.of("SYS_ADMIN"));
        stp.when(() -> StpUtil.getRoleList("st")).thenReturn(List.of("STAFF"));

        assertTrue(engine.isProcessAdmin("wa"));
        assertTrue(engine.isProcessAdmin("sa"));
        assertFalse(engine.isProcessAdmin("st"));
    }

    // ───────── 撤回 / 退回 / 驳回兜底的落点（FR-WF-11：取回任务、退回到指定节点） ─────────

    @Test
    void recall_takesTaskBackToPreviousTaskNode() {
        stubRunningAt(submitFlowDef(), "approve");
        instance.setPrevNode("submit");
        when(taskMapper.selectList(any())).thenReturn(List.of(task));
        when(taskMapper.selectCount(any())).thenReturn(0L);

        engine.recall("PI1", "u1");

        // 下一节点尚未处理：发起人取回任务，待办回到自己的「提交申请」节点
        assertEquals("submit", instance.getCurrentNode());
        assertEquals("approve", instance.getPrevNode());
        assertEquals("RECALLED", task.getStatus());
        ArgumentCaptor<Task> created = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(created.capture());
        assertEquals("submit", created.getValue().getNodeKey());
    }

    @Test
    void recall_deniedWhenSomeoneAtCurrentNodeAlreadyActed() {
        stubRunningAt(submitFlowDef(), "approve");
        when(taskMapper.selectList(any())).thenReturn(List.of(task));
        // 会签场景：同一轮里另一位处理人已经点了同意
        when(taskMapper.selectCount(any())).thenReturn(1L);

        BizException e = assertThrows(BizException.class, () -> engine.recall("PI1", "u1"));

        assertEquals(ErrorCode.W_RECALL_NOT_ALLOWED.getCode(), e.getCode());
        assertEquals("PENDING", task.getStatus());
        verify(taskMapper, never()).insert(any(Task.class));
    }

    @Test
    void return_toTaskNode_createsTaskAtThatNode_andNotifies() {
        stubRunningAt(submitFlowDef(), "approve");
        instance.setPrevNode("submit");

        engine.completeTask("TK1", "RETURN", "请补充发票", null, "submit", null, "u2");

        // 退回到「提交申请」：待办落在该节点本身，而不是它的下一个节点
        assertEquals("submit", instance.getCurrentNode());
        ArgumentCaptor<Task> created = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(created.capture());
        assertEquals("submit", created.getValue().getNodeKey());
        verify(publisher).sendMessage(eq("approve_result"), any());
    }

    @Test
    void return_withoutTarget_goesToPreviousTaskNode() {
        stubRunningAt(submitFlowDef(), "approve");
        instance.setPrevNode("submit");

        engine.completeTask("TK1", "RETURN", "再补一张", null, null, null, "u2");

        assertEquals("submit", instance.getCurrentNode());
        ArgumentCaptor<Task> created = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(created.capture());
        assertEquals("submit", created.getValue().getNodeKey());
    }

    @Test
    void reject_withoutActionEdgesOrTarget_goesToPreviousTaskNode_andNotifies() {
        stubRunningAt(submitFlowDef(), "approve");
        instance.setPrevNode("submit");

        engine.completeTask("TK1", "REJECT", "退回修改", null, null, null, "u2");

        assertEquals("submit", instance.getCurrentNode());
        ArgumentCaptor<Task> created = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(created.capture());
        assertEquals("submit", created.getValue().getNodeKey());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> msg = ArgumentCaptor.forClass(Map.class);
        verify(publisher).sendMessage(eq("approve_result"), msg.capture());
        assertTrue(String.valueOf(msg.getValue().get("message")).contains("被驳回"));
    }

    // ───────── 催办权限 ─────────

    @Test
    void urge_byUnrelatedUser_denied() {
        stubRunningAt(linearDef(), "approve");
        when(taskMapper.selectList(any())).thenReturn(List.of(task));

        BizException e = assertThrows(BizException.class, () -> engine.urge("PI1", "u9"));

        assertEquals(ErrorCode.A_NO_PERMISSION.getCode(), e.getCode());
        assertEquals(0, task.getUrgeCount());
        verify(publisher, never()).sendMessage(any(), any());
    }

    @Test
    void urge_byInitiator_notifiesCurrentAssignees() {
        stubRunningAt(linearDef(), "approve");
        when(taskMapper.selectList(any())).thenReturn(List.of(task));

        int notified = engine.urge("PI1", "u1");

        assertEquals(1, notified);
        assertEquals(1, task.getUrgeCount());
        verify(publisher).sendMessage(eq("urge"), any());
    }

    // ───────── 测试数据 ─────────

    private static final String ATTACHMENT_SCHEMA =
            "{\"fields\":[{\"key\":\"files\",\"label\":\"附件\",\"type\":\"ATTACHMENT\"}]}";

    private static ProcessModel.NodeDef node(String key, String type, String name) {
        ProcessModel.NodeDef n = new ProcessModel.NodeDef();
        n.setKey(key);
        n.setType(type);
        n.setName(name);
        return n;
    }

    private static ProcessModel.FlowDef flow(String from, String to, String condition) {
        ProcessModel.FlowDef f = new ProcessModel.FlowDef();
        f.setFrom(from);
        f.setTo(to);
        f.setCondition(condition);
        return f;
    }

    private static ProcessModel model(List<ProcessModel.NodeDef> nodes, List<ProcessModel.FlowDef> flows) {
        ProcessModel m = new ProcessModel();
        m.setNodes(nodes);
        m.setFlows(flows);
        return m;
    }

    private static ProcessDefinition def(long id, List<ProcessModel.NodeDef> nodes,
                                         List<ProcessModel.FlowDef> flows) {
        ProcessDefinition d = new ProcessDefinition();
        d.setId(id);
        d.setProcKey("p" + id);
        d.setName("测试流程" + id);
        d.setVersion(1);
        d.setStatus("PUBLISHED");
        d.setBizType("MANUAL");
        d.setContent(JsonUtil.toJson(model(nodes, flows)));
        return d;
    }

    private static ProcessModel.NodeDef approval(String key, String name, String assignee) {
        return approval(key, "APPROVAL", name, assignee);
    }

    private static ProcessModel.NodeDef handle(String key, String name, String assignee) {
        return approval(key, "HANDLE", name, assignee);
    }

    private static ProcessModel.NodeDef approval(String key, String type, String name, String assignee) {
        ProcessModel.NodeDef n = node(key, type, name);
        AssigneeDef a = new AssigneeDef();
        a.setType("FIXED_USER");
        a.setValue(assignee);
        a.setPolicy("ANY");
        n.setAssignee(a);
        n.setButtons(List.of("AGREE", "REJECT", "RETURN"));
        return n;
    }

    /** start → approve →(__action==AGREE) end；approve →(__action==REJECT) fix */
    private static ProcessDefinition approvalDef() {
        return def(1L,
                List.of(node("start", "START", "发起"), approval("approve", "主管审批", "u2"),
                        handle("fix", "修改", "u2"), node("end", "END", "结束")),
                List.of(flow("start", "approve", null),
                        flow("approve", "end", "__action == \"AGREE\""),
                        flow("approve", "fix", "__action == \"REJECT\"")));
    }

    /** start → approve → end，出边无条件（存量流程形态） */
    private static ProcessDefinition linearDef() {
        return def(1L,
                List.of(node("start", "START", "发起"), approval("approve", "主管审批", "u2"),
                        node("end", "END", "结束")),
                List.of(flow("start", "approve", null), flow("approve", "end", null)));
    }

    /** start → submit(发起人提交) → approve → end，出边无条件 */
    private static ProcessDefinition submitFlowDef() {
        return def(1L,
                List.of(node("start", "START", "发起"), handle("submit", "提交申请", "u1"),
                        approval("approve", "主管审批", "u2"), node("end", "END", "结束")),
                List.of(flow("start", "submit", null), flow("submit", "approve", null),
                        flow("approve", "end", null)));
    }

    /** 主管审批通过后按 condition 触发 procKey=sub 的内接子流程 */
    private static ProcessDefinition subflowDef(String condition) {
        ProcessModel.NodeDef approve = approval("approve", "主管审批", "u2");
        ProcessModel.SubFlowDef sub = new ProcessModel.SubFlowDef();
        sub.setProcKey("sub");
        sub.setCondition(condition);
        sub.setMode("INNER");
        approve.setSubFlow(sub);
        return def(1L,
                List.of(node("start", "START", "发起"), approve, node("end", "END", "结束")),
                List.of(flow("start", "approve", null), flow("approve", "end", null)));
    }

    /** 主管审批节点的 files 字段按 filesPerm 控制可见性 */
    private static ProcessDefinition attachmentDef(FieldPermDef filesPerm) {
        ProcessModel.NodeDef approve = approval("approve", "主管审批", "u2");
        approve.setFieldPerm(filesPerm == null ? null : Map.of("files", filesPerm));
        return def(1L,
                List.of(node("start", "START", "发起"), approve, node("end", "END", "结束")),
                List.of(flow("start", "approve", null), flow("approve", "end", null)));
    }

    private static FormDefinition form(String schemaJson) {
        FormDefinition f = new FormDefinition();
        f.setId(10L);
        f.setSchemaJson(schemaJson);
        return f;
    }

    private static WfFile file(long id) {
        WfFile f = new WfFile();
        f.setId(id);
        f.setFileName("f" + id);
        f.setStatus("MERGED");
        return f;
    }

    private static Task pendingTask(String id, String nodeKey, String assignee) {
        Task t = new Task();
        t.setId(id);
        t.setInstanceId("PI1");
        t.setNodeKey(nodeKey);
        t.setAssigneeId(assignee);
        t.setStatus("PENDING");
        return t;
    }

    /** 运行中的实例停在 nodeKey，当前处理人 u2，表单数据已有 title */
    private void stubRunningAt(ProcessDefinition d, String nodeKey) {
        instance = new ProcessInstance();
        instance.setId("PI1");
        instance.setDefinitionId(d.getId());
        instance.setTitle("测试流程单");
        instance.setInitiatorId("u1");
        instance.setStatus("RUNNING");
        instance.setCurrentNode(nodeKey);
        instance.setPrevNode("start");
        instance.setFormDataId(5L);
        task = pendingTask("TK1", nodeKey, "u2");
        task.setNodeName("主管审批");
        task.setUrgeCount(0);
        task.setButtons("[\"AGREE\",\"REJECT\",\"RETURN\"]");
        when(taskMapper.selectById("TK1")).thenReturn(task);
        when(instanceMapper.selectById("PI1")).thenReturn(instance);
        when(definitionMapper.selectById(d.getId())).thenReturn(d);
        FormData fd = new FormData();
        fd.setId(5L);
        fd.setInstanceId("PI1");
        fd.setData("{\"title\":\"a\"}");
        fd.setVersion(1);
        when(formDataMapper.selectById(5L)).thenReturn(fd);
    }
}
