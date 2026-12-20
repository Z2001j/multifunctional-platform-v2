package com.mfp.org.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.json.JsonUtil;
import com.mfp.org.entity.Employee;
import com.mfp.org.entity.Group;
import com.mfp.org.entity.GroupMember;
import com.mfp.org.mapper.EmployeeMapper;
import com.mfp.org.mapper.GroupMapper;
import com.mfp.org.mapper.GroupMemberMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 群组服务（FR-SYS-03）：手动圈选 / 规则圈选（供流程处理人、问卷发送等选择）
 */
@Service
@RequiredArgsConstructor
public class GroupService {

    private final GroupMapper groupMapper;
    private final GroupMemberMapper memberMapper;
    private final EmployeeMapper employeeMapper;
    private final DepartmentService departmentService;

    public List<Group> all() {
        return groupMapper.selectList(null);
    }

    public Group byId(Long id) {
        Group g = groupMapper.selectById(id);
        if (g == null) throw new BizException(ErrorCode.NOT_FOUND, "群组不存在");
        return g;
    }

    public Group create(Group g, List<String> empIds) {
        g.setId(null);
        if (g.getStatus() == null) g.setStatus("ENABLED");
        groupMapper.insert(g);
        saveMembers(g.getId(), empIds);
        return g;
    }

    public Group update(Group g, List<String> empIds) {
        Group old = byId(g.getId());
        old.setName(g.getName());
        old.setCode(g.getCode());
        old.setType(g.getType());
        old.setRuleExpr(g.getRuleExpr());
        // 未传的字段保持原值（编辑表单可能只回传部分字段）
        if (g.getOwnerId() != null) old.setOwnerId(g.getOwnerId());
        if (g.getStatus() != null) old.setStatus(g.getStatus());
        groupMapper.updateById(old);
        if (empIds != null) {
            saveMembers(g.getId(), empIds);
        }
        return old;
    }

    @Transactional
    void saveMembers(Long groupId, List<String> empIds) {
        memberMapper.delete(new LambdaQueryWrapper<GroupMember>().eq(GroupMember::getGroupId, groupId));
        if (empIds == null) return;
        Set<String> distinct = new LinkedHashSet<>(empIds);
        for (String empId : distinct) {
            GroupMember m = new GroupMember();
            m.setGroupId(groupId);
            m.setEmpId(empId);
            memberMapper.insert(m);
        }
    }

    public List<String> memberIds(Long groupId) {
        return memberMapper.selectList(new LambdaQueryWrapper<GroupMember>()
                        .eq(GroupMember::getGroupId, groupId))
                .stream().map(GroupMember::getEmpId).toList();
    }

    /** 解析群组成员：MANUAL → 成员表；RULE → 按条件实时圈选 */
    public List<String> resolveMembers(Long groupId) {
        Group g = byId(groupId);
        if ("RULE".equals(g.getType())) {
            return resolveByRule(g.getRuleExpr());
        }
        return memberIds(groupId);
    }

    /** 规则条件：{"deptId":3,"positionId":2,"includeChildren":true} */
    @SuppressWarnings("unchecked")
    public List<String> resolveByRule(String ruleExpr) {
        if (ruleExpr == null || ruleExpr.isBlank()) return List.of();
        Map<String, Object> rule = JsonUtil.fromJson(ruleExpr, Map.class);
        Long deptId = rule.get("deptId") == null ? null : Long.valueOf(String.valueOf(rule.get("deptId")));
        Long positionId = rule.get("positionId") == null ? null : Long.valueOf(String.valueOf(rule.get("positionId")));
        boolean includeChildren = Boolean.TRUE.equals(rule.get("includeChildren"));

        LambdaQueryWrapper<Employee> qw = new LambdaQueryWrapper<Employee>()
                .eq(Employee::getDeleted, false)
                .ne(Employee::getStatus, "RESIGNED");
        if (deptId != null) {
            Set<Long> deptIds = includeChildren ? departmentService.subtreeIds(deptId) : Set.of(deptId);
            qw.in(Employee::getDeptId, deptIds);
        }
        if (positionId != null) {
            qw.eq(Employee::getPositionId, positionId);
        }
        return employeeMapper.selectList(qw).stream().map(Employee::getId).toList();
    }
}
