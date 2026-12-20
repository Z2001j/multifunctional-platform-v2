package com.mfp.api.feign;

import com.mfp.common.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/**
 * 认证域开放接口（mfp-auth 提供，供 workflow 处理人解析等调用）
 */
@FeignClient(name = "mfp-auth", path = "/api/open/auth", contextId = "authClient", configuration = InternalCallFeignConfig.class)
public interface AuthClient {

    /** 指定角色编码下的启用用户 empId 列表（处理人=指定角色） */
    @GetMapping("/role-users/{roleCode}")
    R<List<String>> usersOfRole(@PathVariable("roleCode") String roleCode);
}
