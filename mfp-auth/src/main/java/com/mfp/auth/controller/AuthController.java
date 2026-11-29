package com.mfp.auth.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.mfp.auth.dto.ChangePwdReq;
import com.mfp.auth.dto.LoginReq;
import com.mfp.auth.dto.MeResp;
import com.mfp.auth.service.AuthService;
import com.mfp.common.R;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 认证接口（FR-AUTH）
 */
@RestController
@RequestMapping("/api/web/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public R<Map<String, Object>> login(@Valid @RequestBody LoginReq req, HttpServletRequest request) {
        String ip = clientIp(request);
        AuthService.LoginResult result = authService.login(req.getLoginName(), req.getPassword(), ip);
        return R.ok(Map.of(
                "token", result.token(),
                "needChangePwd", result.needChangePwd(),
                "empId", result.empId()
        ));
    }

    @PostMapping("/logout")
    public R<Void> logout() {
        authService.logout();
        return R.ok();
    }

    @GetMapping("/me")
    public R<MeResp> me() {
        return R.ok(authService.me());
    }

    @PutMapping("/password")
    public R<Void> password(@Valid @RequestBody ChangePwdReq req) {
        authService.changePassword(req.getOldPassword(), req.getNewPassword());
        return R.ok();
    }

    private String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        return xff != null ? xff.split(",")[0].trim() : request.getRemoteAddr();
    }
}
