package com.mfp.org.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.org.entity.Group;
import com.mfp.org.service.GroupService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 群组管理（FR-SYS-03）：手动圈选 / 规则圈选
 */
@RestController
@RequestMapping("/api/web/org/groups")
@RequiredArgsConstructor
public class GroupController {

    private final GroupService groupService;

    @Data
    public static class SaveGroupReq {
        private Group group;
        private List<String> empIds;
    }

    @GetMapping
    public R<List<Group>> all() {
        return R.ok(groupService.all());
    }

    @PostMapping
    @SaCheckPermission("sys:group:manage")
    @Audit(module = "系统管理", action = "新增群组", key = "req.group.name")
    public R<Group> create(@RequestBody SaveGroupReq req) {
        return R.ok(groupService.create(req.getGroup(), req.getEmpIds()));
    }

    @PutMapping("/{id}")
    @SaCheckPermission("sys:group:manage")
    @Audit(module = "系统管理", action = "修改群组", key = "id")
    public R<Group> update(@PathVariable Long id, @RequestBody SaveGroupReq req) {
        req.getGroup().setId(id);
        return R.ok(groupService.update(req.getGroup(), req.getEmpIds()));
    }

    @GetMapping("/{id}/members")
    public R<List<String>> members(@PathVariable Long id) {
        return R.ok(groupService.memberIds(id));
    }

    /** 解析后成员（RULE 群组实时圈选），供前端预览与流程处理人解析 */
    @GetMapping("/{id}/resolve")
    public R<List<String>> resolve(@PathVariable Long id) {
        return R.ok(groupService.resolveMembers(id));
    }
}
