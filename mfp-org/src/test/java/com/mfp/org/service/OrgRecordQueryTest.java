package com.mfp.org.service;

import com.mfp.api.feign.WfClient;
import com.mfp.common.PageResult;
import com.mfp.org.entity.Department;
import com.mfp.org.entity.EmpNoHistory;
import com.mfp.org.entity.Employee;
import com.mfp.org.entity.Position;
import com.mfp.org.entity.TransferLog;
import com.mfp.org.kafka.KafkaPublishers;
import com.mfp.org.mapper.*;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 记录查询单测：换工号管理 / 离职转岗 页面的列表接口要把平台人员 ID 翻译成姓名、部门与岗位名称。
 */
@ExtendWith(MockitoExtension.class)
class OrgRecordQueryTest {

    @Mock private EmployeeMapper employeeMapper;
    @Mock private EmpNoHistoryMapper noHistoryMapper;
    @Mock private TransferLogMapper transferLogMapper;
    @Mock private SeqMapper seqMapper;
    @Mock private KafkaPublishers publishers;
    @Mock private DepartmentService departmentService;
    @Mock private PositionService positionService;
    @Mock private WfClient wfClient;
    @InjectMocks private EmployeeService service;

    private Employee emp(String id, String name) {
        Employee e = new Employee();
        e.setId(id);
        e.setName(name);
        return e;
    }

    @Test
    void 换工号记录_分页返回并补齐员工与操作人姓名() {
        EmpNoHistory h = new EmpNoHistory();
        h.setId(9L);
        h.setEmpId("10000000003");
        h.setOldShortNo("h1");
        h.setNewShortNo("h2");
        h.setReason("调整");
        h.setOperatorId("10000000001");
        h.setCreatedAt(LocalDateTime.of(2026, 12, 20, 9, 0));
        Page<EmpNoHistory> page = new Page<>(2, 20);
        page.setRecords(List.of(h));
        page.setTotal(21);
        when(noHistoryMapper.selectPage(any(), any())).thenReturn(page);
        when(employeeMapper.selectBatchIds(any())).thenReturn(List.of(
                emp("10000000003", "回归测试甲"), emp("10000000001", "张三")));

        PageResult<Map<String, Object>> result = service.noChangeRecords(2, 20);

        assertEquals(21, result.getTotal());
        Map<String, Object> row = result.getList().get(0);
        assertEquals("回归测试甲", row.get("empName"));
        assertEquals("张三", row.get("operatorName"));
        assertEquals("h2", row.get("newShortNo"));
        assertEquals("调整", row.get("reason"));
        assertNull(row.get("batchNo"), "单个换号没有批次号");
    }

    @Test
    void 换工号记录_查不到员工时姓名留空不报错() {
        EmpNoHistory h = new EmpNoHistory();
        h.setEmpId("gone");
        h.setOperatorId("gone");
        Page<EmpNoHistory> page = new Page<>(1, 20);
        page.setRecords(List.of(h));
        when(noHistoryMapper.selectPage(any(), any())).thenReturn(page);
        when(employeeMapper.selectBatchIds(any())).thenReturn(List.of());

        Map<String, Object> row = service.noChangeRecords(1, 20).getList().get(0);

        assertNull(row.get("empName"));
        assertEquals("gone", row.get("empId"));
    }

    @Test
    void 转岗记录_补齐新旧部门与岗位名称() {
        TransferLog t = new TransferLog();
        t.setId(5L);
        t.setEmpId("10000000003");
        t.setOldDeptId(2L);
        t.setNewDeptId(6L);
        t.setOldPositionId(1L);
        t.setNewPositionId(2L);
        t.setOperatorId("10000000001");
        Page<TransferLog> page = new Page<>(1, 20);
        page.setRecords(List.of(t));
        page.setTotal(1);
        when(transferLogMapper.selectPage(any(), any())).thenReturn(page);
        when(employeeMapper.selectBatchIds(any())).thenReturn(List.of(
                emp("10000000003", "回归测试甲"), emp("10000000001", "张三")));
        when(departmentService.all()).thenReturn(List.of(dept(2L, "技术部"), dept(6L, "产品部")));
        when(positionService.all()).thenReturn(List.of(pos(1L, "部门经理"), pos(2L, "后端开发")));

        Map<String, Object> row = service.transferRecords(1, 20).getList().get(0);

        assertEquals("回归测试甲", row.get("empName"));
        assertEquals("技术部", row.get("oldDeptName"));
        assertEquals("产品部", row.get("newDeptName"));
        assertEquals("部门经理", row.get("oldPositionName"));
        assertEquals("后端开发", row.get("newPositionName"));
        assertEquals("张三", row.get("operatorName"));
    }

    @Test
    void 人员姓名映射_按ID批量返回() {
        when(employeeMapper.selectBatchIds(any())).thenReturn(List.of(emp("1", "张三"), emp("2", "李四")));

        Map<String, String> names = service.namesOf(java.util.Arrays.asList("1", "2", "1", null));

        assertEquals(Map.of("1", "张三", "2", "李四"), names);
    }

    @Test
    void 人员姓名映射_空列表不查库() {
        assertTrue(service.namesOf(List.of()).isEmpty());

        verify(employeeMapper, never()).selectBatchIds(any());
    }

    private Department dept(Long id, String name) {
        Department d = new Department();
        d.setId(id);
        d.setName(name);
        return d;
    }

    private Position pos(Long id, String name) {
        Position p = new Position();
        p.setId(id);
        p.setName(name);
        return p;
    }
}
