package com.mfp.org.service;

import com.mfp.org.entity.Group;
import com.mfp.org.entity.GroupMember;
import com.mfp.org.mapper.EmployeeMapper;
import com.mfp.org.mapper.GroupMapper;
import com.mfp.org.mapper.GroupMemberMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 群组修改单测：页面可编辑的字段（含负责人）都要写回。
 */
@ExtendWith(MockitoExtension.class)
class GroupServiceTest {

    @Mock private GroupMapper groupMapper;
    @Mock private GroupMemberMapper memberMapper;
    @Mock private EmployeeMapper employeeMapper;
    @Mock private DepartmentService departmentService;

    @InjectMocks private GroupService service;

    @Test
    void update_writesAllEditableFields_includingOwner() {
        Group old = new Group();
        old.setId(3L);
        old.setOwnerId("10000000001");
        when(groupMapper.selectById(3L)).thenReturn(old);
        Group req = new Group();
        req.setId(3L);
        req.setName("华东财务组");
        req.setCode("EAST_FIN");
        req.setType("RULE");
        req.setRuleExpr("{\"deptId\":6}");
        req.setOwnerId("10000000002");
        req.setStatus("DISABLED");

        service.update(req, null);

        ArgumentCaptor<Group> saved = ArgumentCaptor.forClass(Group.class);
        verify(groupMapper).updateById(saved.capture());
        Group g = saved.getValue();
        assertEquals("华东财务组", g.getName());
        assertEquals("EAST_FIN", g.getCode());
        assertEquals("RULE", g.getType());
        assertEquals("{\"deptId\":6}", g.getRuleExpr());
        assertEquals("10000000002", g.getOwnerId());
        assertEquals("DISABLED", g.getStatus());
        verify(memberMapper, never()).delete(any());
    }

    @Test
    void update_withMembers_replacesMembers() {
        Group old = new Group();
        old.setId(3L);
        when(groupMapper.selectById(3L)).thenReturn(old);

        Group req = new Group();
        req.setId(3L);
        service.update(req, java.util.List.of("10000000003", "10000000003"));

        verify(memberMapper).delete(any());
        verify(memberMapper, times(1)).insert(any(GroupMember.class));
    }

    @Test
    void create_savesGroupAndMembers() {
        Group g = new Group();
        g.setName("Java 组");

        service.create(g, java.util.List.of("10000000001"));

        assertEquals("ENABLED", g.getStatus());
        verify(groupMapper).insert(g);
        verify(memberMapper).insert(any(GroupMember.class));
    }
}
