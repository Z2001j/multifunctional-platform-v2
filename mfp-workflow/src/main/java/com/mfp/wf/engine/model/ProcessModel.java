package com.mfp.wf.engine.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 流程定义模型（存 definition.content JSONB，见系统设计文档 §4.3.1）
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProcessModel {

    private List<NodeDef> nodes;
    private List<FlowDef> flows;

    public NodeDef node(String key) {
        return nodes.stream().filter(n -> n.getKey().equals(key)).findFirst().orElse(null);
    }

    public List<FlowDef> flowsFrom(String nodeKey) {
        return flows.stream().filter(f -> f.getFrom().equals(nodeKey)).toList();
    }

    /** 连线定义：condition 满足时走此线（网关/条件路由） */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FlowDef {
        private String from;
        private String to;
        /** Aviator 条件表达式，变量 = 表单数据；空 = 无条件 */
        private String condition;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class NodeDef {
        private String key;
        /** START/APPROVAL/HANDLE/CC/SERVICE/EXCLUSIVE_GATEWAY/PARALLEL_GATEWAY/END */
        private String type;
        private String name;
        private AssigneeDef assignee;
        private String formKey;
        private List<String> buttons;
        private List<ButtonRule> buttonRules;
        private Boolean todo;
        private MessageDef message;
        /** 字段级权限：fieldKey → view/edit 规则（安全红线 FR-WF-12） */
        private Map<String, FieldPermDef> fieldPerm;
        private Integer timeoutHours;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AssigneeDef {
        /** FIXED_USER / FORM_FIELD / ROLE / GROUP / CONDITION / INITIATOR */
        private String type;
        private String value;
        /** ANY 或签 / ALL 会签 / SEQUENCE 依次 */
        private String policy;
        /** CONDITION 型：条件表达式 + 命中后的处理人定义 */
        private String expr;
        private AssigneeDef then;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ButtonRule {
        private String button;
        private String when;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MessageDef {
        private String template;
        private List<String> channels;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FieldPermDef {
        /** all / related / role:XXX / never */
        private String view;
        private String edit;
    }
}
