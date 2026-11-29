package com.mfp.msg;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 消息域服务：模板/站内信/渠道适配/审计日志落库
 */
@EnableAsync
@SpringBootApplication(scanBasePackages = {"com.mfp.msg", "com.mfp.common.web"})
public class MessageApplication {

    public static void main(String[] args) {
        SpringApplication.run(MessageApplication.class, args);
    }
}
