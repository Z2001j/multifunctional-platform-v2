package com.mfp.wf.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mfp.api.dto.EmployeeDTO;
import com.mfp.api.feign.OrgClient;
import com.mfp.common.PageResult;
import com.mfp.common.R;
import com.mfp.wf.engine.model.ProcessModel;
import com.mfp.wf.entity.InstanceLog;
import com.mfp.wf.entity.ProcessDefinition;
import com.mfp.wf.entity.ProcessInstance;
import com.mfp.wf.entity.Task;
import com.mfp.wf.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * 待办/已办/我发起的/抄送我的 列表单测：
 * 列表要带流程标题、发起人姓名、当前节点名（页面不再显示平台 ID 和节点 key），
 * 抄送列表在没有抄送记录时必须返回空页而不是全部实例。纯 Mockito，不起 Spring 容器。
 */
class InstanceListEnrichTest {

    private InstanceQueryService service;
    private TaskMapper taskMapper;
    private ProcessInstanceMapper instanceMapper;
    private InstanceLogMapper logMapper;
    private ProcessDefinitionMapper definitionMapper;
    private WorkflowEngine engine;
    private OrgClient orgClient;

    @BeforeEach
    void setUp() {
        instanceMapper = mock(ProcessInstanceMapper.class);
        taskMapper = mock(TaskMapper.class);
        logMapper = mock(InstanceLogMapper.class);
        definitionMapper = mock(ProcessDefinitionMapper.class);
        engine = mock(WorkflowEngine.class);
        orgClient = mock(OrgClient.class);
        service = new InstanceQueryService(instanceMapper, taskMapper, logMapper, mock(FormDataMapper.class),
                definitionMapper, mock(SurveyTargetMapper.class), mock(FormDefinitionMapper.class), engine,
                mock(ProcessAttachmentMapper.class), mock(WfFileMapper.class), orgClient);
    }

    private Task task(String id, String instanceId) {
        Task t = new Task();
        t.setId(id);
        t.setInstanceId(instanceId);
        t.setNodeKey("approve");
        t.setNodeName("主管审批");
        return t;
    }

    private ProcessInstance instance(String id, String initiatorId, String currentNode) {
        ProcessInstance i = new ProcessInstance();
        i.setId(id);
        i.setDefinitionId(1L);
        i.setTitle("E2E报销流程");
        i.setInitiatorId(initiatorId);
        i.setCurrentNode(currentNode);
        return i;
    }

    private ProcessDefinition definition() {
        ProcessDefinition def = new ProcessDefinition();
        def.setId(1L);
        def.setProcKey("expense");
        def.setName("报销流程");
        def.setVersion(1);
        ProcessModel.NodeDef approve = new ProcessModel.NodeDef();
        approve.setKey("approve");
        approve.setType("APPROVAL");
        approve.setName("主管审批");
        ProcessModel.NodeDef end = new ProcessModel.NodeDef();
        end.setKey("end");
        end.setType("END");
        end.setName("结束");
        ProcessModel model = new ProcessModel();
        model.setNodes(List.of(approve, end));
        model.setFlows(List.of());
        when(engine.parseModel(def)).thenReturn(model);
        return def;
    }

    private void stubNames() {
        EmployeeDTO zhang = new EmployeeDTO();
        zhang.setEmpId("10000000001");
        zhang.setName("张三");
        when(orgClient.batchEmployees(anyList())).thenReturn(R.ok(List.of(zhang)));
    }

    @Test
    void 待办列表_补流程标题与发起人姓名() {
        Page<Task> page = new Page<>(1, 20);
        page.setRecords(List.of(task("TK1", "PI1")));
        page.setTotal(1);
        when(taskMapper.selectPage(any(), any())).thenReturn(page);
        when(instanceMapper.selectBatchIds(any())).thenReturn(List.of(instance("PI1", "10000000001", "approve")));
        stubNames();

        PageResult<Task> result = service.todo("10000000004", 1, 20);

        Task row = result.getList().get(0);
        assertEquals("E2E报销流程", row.getInstanceTitle());
        assertEquals("张三", row.getInitiatorName());
    }

    @Test
    void 已办列表_同样补标题与姓名() {
        Page<Task> page = new Page<>(1, 20);
        page.setRecords(List.of(task("TK1", "PI1")));
        when(taskMapper.selectPage(any(), any())).thenReturn(page);
        when(instanceMapper.selectBatchIds(any())).thenReturn(List.of(instance("PI1", "10000000001", "end")));
        stubNames();

        assertEquals("E2E报销流程", service.done("10000000004", 1, 20).getList().get(0).getInstanceTitle());
    }

    @Test
    void 已办列表_退回与驳回按轨迹区分() {
        Task returned = task("TK1", "PI1");
        returned.setAssigneeId("10000000004");
        returned.setFinishedAt(java.time.LocalDateTime.of(2026, 12, 20, 10, 0));
        Task rejected = task("TK2", "PI2");
        rejected.setAssigneeId("10000000004");
        rejected.setFinishedAt(java.time.LocalDateTime.of(2026, 12, 20, 11, 0));
        Page<Task> page = new Page<>(1, 20);
        page.setRecords(List.of(returned, rejected));
        when(taskMapper.selectPage(any(), any())).thenReturn(page);
        when(instanceMapper.selectBatchIds(any())).thenReturn(List.of(
                instance("PI1", "10000000001", "start"), instance("PI2", "10000000001", "end")));
        when(logMapper.selectList(any())).thenReturn(List.of(
                trace("PI1", "10000000004", "RETURN", java.time.LocalDateTime.of(2026, 12, 20, 10, 0, 2)),
                trace("PI2", "10000000004", "REJECT", java.time.LocalDateTime.of(2026, 12, 20, 11, 0, 1))));

        List<Task> rows = service.done("10000000004", 1, 20).getList();

        assertEquals("RETURN", rows.get(0).getAction());
        assertEquals("REJECT", rows.get(1).getAction());
    }

    private InstanceLog trace(String instanceId, String operatorId, String action, java.time.LocalDateTime at) {
        InstanceLog log = new InstanceLog();
        log.setInstanceId(instanceId);
        log.setNodeKey("approve");
        log.setOperatorId(operatorId);
        log.setAction(action);
        log.setCreatedAt(at);
        return log;
    }

    @Test
    void 姓名服务不可用_回退显示平台ID() {
        Page<Task> page = new Page<>(1, 20);
        page.setRecords(List.of(task("TK1", "PI1")));
        when(taskMapper.selectPage(any(), any())).thenReturn(page);
        when(instanceMapper.selectBatchIds(any())).thenReturn(List.of(instance("PI1", "10000000001", "approve")));
        when(orgClient.batchEmployees(anyList())).thenThrow(new IllegalStateException("org down"));

        Task row = service.todo("10000000004", 1, 20).getList().get(0);

        assertEquals("E2E报销流程", row.getInstanceTitle());
        assertEquals("10000000001", row.getInitiatorName());
    }

    @Test
    void 我发起的_补当前节点名与发起人姓名() {
        Page<ProcessInstance> page = new Page<>(1, 20);
        page.setRecords(List.of(instance("PI1", "10000000004", "end")));
        page.setTotal(1);
        when(instanceMapper.selectPage(any(), any())).thenReturn(page);
        ProcessDefinition def = definition();
        when(definitionMapper.selectById(1L)).thenReturn(def);
        EmployeeDTO me = new EmployeeDTO();
        me.setEmpId("10000000004");
        me.setName("回归测试乙");
        when(orgClient.batchEmployees(anyList())).thenReturn(R.ok(List.of(me)));

        ProcessInstance row = service.initiated("10000000004", 1, 20).getList().get(0);

        assertEquals("结束", row.getCurrentNodeName());
        assertEquals("回归测试乙", row.getInitiatorName());
    }

    @Test
    void 抄送我的_没有抄送记录_返回空页() {
        when(logMapper.selectList(any())).thenReturn(List.of());

        PageResult<ProcessInstance> result = service.cc("10000000004", 1, 20);

        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        verify(instanceMapper, never()).selectPage(any(), any());
    }

    @Test
    void 抄送我的_只返回抄送给当前人的实例() {
        InstanceLog cc = new InstanceLog();
        cc.setInstanceId("PI9");
        when(logMapper.selectList(any())).thenReturn(List.of(cc));
        Page<ProcessInstance> page = new Page<>(1, 20);
        page.setRecords(List.of(instance("PI9", "10000000001", "approve")));
        page.setTotal(1);
        when(instanceMapper.selectPage(any(), any())).thenReturn(page);
        ProcessDefinition def = definition();
        when(definitionMapper.selectById(1L)).thenReturn(def);
        stubNames();

        PageResult<ProcessInstance> result = service.cc("10000000004", 1, 20);

        assertEquals(1, result.getTotal());
        assertEquals("主管审批", result.getList().get(0).getCurrentNodeName());
        assertEquals("张三", result.getList().get(0).getInitiatorName());
    }
}
