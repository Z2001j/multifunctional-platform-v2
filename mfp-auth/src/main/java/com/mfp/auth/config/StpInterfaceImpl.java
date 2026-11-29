package com.mfp.auth.config;

import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 权限数据源：登录时权限码/角色写入 Sa-Token 会话（Redis 共享），
 * 所有服务共用同一份会话，本服务与其他服务的 StpInterface 均从会话读取。
 */
@Component
public class StpInterfaceImpl implements StpInterface {

    public static final String KEY_PERMS = "perms";
    public static final String KEY_ROLES = "roles";

    @Override
    @SuppressWarnings("unchecked")
    public List<String> getPermissionList(Object loginId, String loginType) {
        Object v = StpUtil.getSessionByLoginId(loginId).get(KEY_PERMS);
        return v instanceof List<?> list ? (List<String>) list : List.of();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> getRoleList(Object loginId, String loginType) {
        Object v = StpUtil.getSessionByLoginId(loginId).get(KEY_ROLES);
        return v instanceof List<?> list ? (List<String>) list : List.of();
    }
}
