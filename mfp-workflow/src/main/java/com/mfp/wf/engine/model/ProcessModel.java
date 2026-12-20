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

        /* ---------- 节点导航层级（可选，缺省按扁平流程展示） ---------- */
        /** 父节点 key：填了则该节点作为子节点挂载到父节点下（阶段/子步骤、主节点/子节点） */
        private String parentKey;
        /** 展示层级；通常由 parentKey 推导，设计器可显式指定（0=顶层） */
        private Integer level;

        /* ---------- 子流程规则（可选；任务同意后按条件创建子流程） ---------- */
        private SubFlowDef subFlow;

        /* ---------- 节点展示属性（可选，设计器保存进 definition.content） ---------- */
        /** 节点标签文本（如「必审」「可并行」） */
        private String tag;
        /** 标签颜色：token 名或色值字符串 */
        private String tagColor;
        /** 节点说明（给处理人看的补充描述） */
        private String description;
    }

    /**
     * 子流程定义：任务通过（AGREE）后按 condition 判定是否创建子流程实例。
     * mode=INNER：挂载到本节点下（导航里先显示子流程单号，再展开其节点）
     * mode=OUTER：独立流程，不挂到本节点导航下
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SubFlowDef {
        /** 被调用流程的 procKey */
        private String procKey;
        /** Aviator 条件表达式，变量=表单数据；空=总是创建 */
        private String condition;
        /** INNER / OUTER，默认 INNER */
        private String mode;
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
