package com.mfp.wf;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 流程域服务：自研流程引擎/表单引擎/字段级权限/问卷/元数据绑定
 */
@EnableScheduling
@EnableFeignClients(basePackages = "com.mfp.api")
@SpringBootApplication(scanBasePackages = {"com.mfp.wf", "com.mfp.common.web"})
public class WorkflowApplication {

    public static void main(String[] args) {
        SpringApplication.run(WorkflowApplication.class, args);
    }
}
