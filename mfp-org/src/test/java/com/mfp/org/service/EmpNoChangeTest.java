package com.mfp.org.service;

import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.api.event.OrgEvent;
import com.mfp.common.id.EmpNoUtil;
import com.mfp.common.id.PinyinUtil;
import com.mfp.org.entity.EmpNoHistory;
import com.mfp.org.entity.Employee;
import com.mfp.org.mapper.*;
import com.mfp.org.kafka.KafkaPublishers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 换工号单测（FR-EMP-03）：仅在职可换、占用校验、历史留痕、事件发布。
 */
@ExtendWith(MockitoExtension.class)
class EmpNoChangeTest {

    @Mock private EmployeeMapper employeeMapper;
    @Mock private EmpNoHistoryMapper noHistoryMapper;
    @Mock private TransferLogMapper transferLogMapper;
    @Mock private SeqMapper seqMapper;
    @Mock private KafkaPublishers publishers;
    @Mock private DepartmentService departmentService;
    @Mock private PositionService positionService;
    @InjectMocks private EmployeeService service;

    private Employee emp;

    @BeforeEach
    void setUp() {
        emp = new Employee();
        emp.setId("E1");
                emp.setName("张三");
        emp.setEmpNo(1L);
        emp.setLongNo(PinyinUtil.longNo("张三", 1));
        emp.setShortNo(PinyinUtil.shortNo("张三", 1));
        emp.setStatus("ACTIVE");
    }

    @Test
    void changeNo_resigned_rejected() {
        emp.setStatus("RESIGNED");
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);
        BizException e = assertThrows(BizException.class,
                () -> service.changeNo("10000000001", 2L, "测试", "op"));
        assertEquals(ErrorCode.O_EMP_RESIGNED.getCode(), e.getCode());
        verify(employeeMapper, never()).updateById(any(Employee.class));
    }

    @Test
    void changeNo_occupied_rejected() {
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);
        when(employeeMapper.selectCount(any())).thenReturn(1L);
        BizException e = assertThrows(BizException.class,
                () -> service.changeNo("10000000001", 2L, "测试", "op"));
        assertEquals(ErrorCode.O_NEW_NO_OCCUPIED.getCode(), e.getCode());
        verify(noHistoryMapper, never()).insert(any(EmpNoHistory.class));
    }

    @Test
    void changeNo_success_updatesNoHistoryAndPublishesEvent() {
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);
        when(employeeMapper.selectCount(any())).thenReturn(0L);

        Map<String, Object> result = service.changeNo("10000000001", 2L, "工号调整", "operator-1");

        assertEquals("00000002", result.get("empNoDisplay"));
        assertEquals(2L, emp.getEmpNo());
        assertEquals("z00000002", emp.getShortNo());
        assertEquals("zhang san 00000002", emp.getLongNo());
        assertEquals("operator-1", emp.getUpdatedBy());

        ArgumentCaptor<EmpNoHistory> hist = ArgumentCaptor.forClass(EmpNoHistory.class);
        verify(noHistoryMapper).insert(hist.capture());
        assertEquals(1L, hist.getValue().getOldEmpNo());
        assertEquals(2L, hist.getValue().getNewEmpNo());
        assertEquals("z00000001", hist.getValue().getOldShortNo());
        assertEquals("z00000002", hist.getValue().getNewShortNo());
        assertEquals("工号调整", hist.getValue().getReason());

        ArgumentCaptor<OrgEvent> event = ArgumentCaptor.forClass(OrgEvent.class);
        verify(publishers).publishOrgEvent(event.capture());
        assertEquals(OrgEvent.EMP_NO_CHANGED, event.getValue().getType());
        assertTrue(event.getValue().getPayload().contains("z00000002"));
    }

    @Test
    void changeNo_outOfRange_rejected() {
        when(employeeMapper.selectById("10000000001")).thenReturn(emp);
        assertThrows(IllegalArgumentException.class,
                () -> service.changeNo("10000000001", 100_000_000L, "越界", "op"));
    }
}
