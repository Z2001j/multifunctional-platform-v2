package com.mfp.auth.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.auth.entity.UserRole;
import com.mfp.auth.mapper.UserRoleMapper;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 认证域开放接口（服务间调用：workflow 处理人解析等）
 */
@RestController
@RequestMapping("/api/open/auth")
@RequiredArgsConstructor
public class AuthOpenController {

    private final UserRoleMapper userRoleMapper;
    private final com.mfp.auth.mapper.RoleMapper roleMapper;

    /** 指定角色编码下的启用用户 empId 列表（FR-WF-10 处理人=指定角色） */
    @GetMapping("/role-users/{roleCode}")
    public R<List<String>> usersOfRole(@PathVariable String roleCode) {
        var role = roleMapper.selectOne(new LambdaQueryWrapper<com.mfp.auth.entity.Role>()
                .eq(com.mfp.auth.entity.Role::getCode, roleCode)
                .eq(com.mfp.auth.entity.Role::getStatus, "ENABLED"));
        if (role == null) {
            return R.ok(List.of());
        }
        return R.ok(userRoleMapper.selectList(new LambdaQueryWrapper<UserRole>()
                        .eq(UserRole::getRoleId, role.getId()))
                .stream().map(UserRole::getEmpId).toList());
    }
}
