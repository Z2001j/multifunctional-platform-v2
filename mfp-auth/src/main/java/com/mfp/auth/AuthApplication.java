package com.mfp.auth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 认证授权服务：登录/会话/密码策略/菜单权限/系统管理
 */
@EnableAsync
@EnableFeignClients(basePackages = "com.mfp.api")
@SpringBootApplication(scanBasePackages = {"com.mfp.auth", "com.mfp.common.web"})
public class AuthApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
    }
}
