package com.mfp.org.service;

import com.mfp.api.event.OrgEvent;
import com.mfp.api.feign.WfClient;
import com.mfp.common.BizException;
import com.mfp.common.R;
import com.mfp.org.entity.Employee;
import com.mfp.org.kafka.KafkaPublishers;
import com.mfp.org.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 员工状态流转单测（FR-EMP-06）：离职阻断/带策略放行、撤销离职仅限已离职。
 */
@ExtendWith(MockitoExtension.class)
class EmployeeStateFlowTest {

    @Mock private EmployeeMapper employeeMapper;
    @Mock private EmpNoHistoryMapper noHistoryMapper;
    @Mock private TransferLogMapper transferLogMapper;
    @Mock private SeqMapper seqMapper;
    @Mock private KafkaPublishers publishers;
    @Mock private DepartmentService departmentService;
    @Mock private PositionService positionService;
    @Mock private WfClient wfClient;
    @InjectMocks private EmployeeService service;

    private Employee emp;

    @BeforeEach
    void setUp() {
        emp = new Employee();
        emp.setId("10000000001");
        emp.setName("张三");
        emp.setEmpNo(1L);
        emp.setStatus("ACTIVE");
    }

    @Test
    void requireEmployee_missing_throws() {
        when(employeeMapper.selectById("10000000001")).thenReturn(null);
        assertThrows(BizException.class, () -> service.requireEmployee("10000000001"));
    }

    @Test
    void requireEmployee_deleted_throws() {
        emp.setDeleted(true);
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);
        assertThrows(BizException.class, () -> service.requireEmployee("10000000001"));
    }

    @Test
    void resign_withPendingTasks_andNoPolicy_blocked() {
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);
        when(wfClient.todoCount("10000000001")).thenReturn(R.ok(3L));
        BizException e = assertThrows(BizException.class,
                () -> service.resign("10000000001", LocalDate.now(), "离职", null, null, "op"));
        assertTrue(e.getMessage().contains("3 个未办结待办"));
        assertEquals("ACTIVE", emp.getStatus());
    }

    @Test
    void resign_withPolicy_allowed_andEventPublished() {
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);
        when(wfClient.todoCount("10000000001")).thenReturn(R.ok(2L));

        Employee result = service.resign("10000000001", LocalDate.now(), "离职", "TRANSFER", "10000000002", "op");

        assertEquals("RESIGNED", result.getStatus());
        assertNotNull(result.getLeaveDate());
        ArgumentCaptor<OrgEvent> event = ArgumentCaptor.forClass(OrgEvent.class);
        verify(publishers).publishOrgEvent(event.capture());
        assertEquals(OrgEvent.EMP_RESIGNED, event.getValue().getType());
        assertTrue(event.getValue().getPayload().contains("TRANSFER"));
        assertTrue(event.getValue().getPayload().contains("10000000002"));
    }

    @Test
    void resign_noTasks_allowed() {
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);
        when(wfClient.todoCount("10000000001")).thenReturn(R.ok(0L));
        Employee result = service.resign("10000000001", LocalDate.now(), "离职", null, null, "op");
        assertEquals("RESIGNED", result.getStatus());
    }

    @Test
    void resignCancel_fromActive_rejected() {
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);
        assertThrows(BizException.class, () -> service.resignCancel("10000000001", "op"));
    }

    @Test
    void resignCancel_fromResigned_restoresActive() {
        emp.setStatus("RESIGNED");
        emp.setLeaveDate(LocalDate.now().minusDays(1));
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);

        Employee result = service.resignCancel("10000000001", "op");
        assertEquals("ACTIVE", result.getStatus());
        assertNull(result.getLeaveDate());
        assertNull(result.getLeaveReason());

        ArgumentCaptor<OrgEvent> event = ArgumentCaptor.forClass(OrgEvent.class);
        verify(publishers).publishOrgEvent(event.capture());
        assertEquals(OrgEvent.EMP_RESIGN_CANCELLED, event.getValue().getType());
    }

    @Test
    void pendingTodoCount_returnsWorkflowCount() {
        when(wfClient.todoCount("10000000001")).thenReturn(R.ok(3L));

        assertEquals(3L, service.pendingTodoCount("10000000001"));
    }

    @Test
    void pendingTodoCount_workflowDown_returnsZero() {
        when(wfClient.todoCount("10000000001")).thenThrow(new IllegalStateException("wf down"));

        assertEquals(0L, service.pendingTodoCount("10000000001"));
    }

    @Test
    void pendingTodoCount_emptyResponse_returnsZero() {
        when(wfClient.todoCount("10000000001")).thenReturn(null);

        assertEquals(0L, service.pendingTodoCount("10000000001"));
    }
}
