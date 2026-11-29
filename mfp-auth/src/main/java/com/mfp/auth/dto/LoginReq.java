package com.mfp.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginReq {

    @NotBlank(message = "账号不能为空")
    private String loginName;

    @NotBlank(message = "密码不能为空")
    private String password;
}
