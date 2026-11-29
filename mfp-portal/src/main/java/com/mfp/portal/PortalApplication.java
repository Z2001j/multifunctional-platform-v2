package com.mfp.portal;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 门户服务：首页组件注册/个人布局/默认模板/组件数据源
 */
@EnableAsync
@EnableFeignClients(basePackages = "com.mfp.api")
@SpringBootApplication(scanBasePackages = {"com.mfp.portal", "com.mfp.common.web"})
public class PortalApplication {

    public static void main(String[] args) {
        SpringApplication.run(PortalApplication.class, args);
    }
}
