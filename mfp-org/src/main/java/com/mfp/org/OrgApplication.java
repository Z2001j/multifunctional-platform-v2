package com.mfp.org;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 组织域服务：员工档案/工号体系/换工号/转岗离职/部门/岗位/群组/导入导出
 */
@EnableAsync
@EnableFeignClients(basePackages = "com.mfp.api")
@SpringBootApplication(scanBasePackages = {"com.mfp.org", "com.mfp.common.web"})
public class OrgApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrgApplication.class, args);
    }
}
