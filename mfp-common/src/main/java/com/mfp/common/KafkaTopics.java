package com.mfp.common;

/**
 * Kafka topic 常量（见系统设计文档 §3.3）
 */
public final class KafkaTopics {

    private KafkaTopics() {
    }

    /** 流程事件：实例创建/节点流转/办结/撤单 */
    public static final String PROCESS_EVENT = "mfp-process-event";
    /** 待办生成/取消 */
    public static final String TODO = "mfp-todo";
    /** 统一消息发送指令（按模板渲染） */
    public static final String MSG_SEND = "mfp-msg-send";
    /** 元数据绑定字段同步事件 */
    public static final String META_SYNC = "mfp-meta-sync";
    /** 组织事件：员工创建/换号/离职/转岗/导入 */
    public static final String ORG_EVENT = "mfp-org-event";
    /** 审计日志（各服务 → message 落库） */
    public static final String AUDIT = "mfp-audit";
}
