package com.mfp.wf.engine;

import com.mfp.wf.engine.model.ProcessModel;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 节点按钮快照解析（FR-WF-11）：
 * 基础按钮 = 节点配置 buttons；规则按钮 = buttonRules 满足条件时追加。
 * 条件变量：{status: 实例状态, node: 节点key, roles: 当前用户角色}
 */
public final class ButtonRuleEvaluator {

    private ButtonRuleEvaluator() {
    }

    public static List<String> resolve(ProcessModel.NodeDef node, String instanceStatus,
                                       List<String> userRoles) {
        Set<String> buttons = new java.util.LinkedHashSet<>();
        if (node.getButtons() != null) {
            buttons.addAll(node.getButtons());
        }
        if (node.getButtonRules() != null) {
            for (ProcessModel.ButtonRule rule : node.getButtonRules()) {
                Map<String, Object> vars = Map.of(
                        "status", instanceStatus == null ? "" : instanceStatus,
                        "node", node.getKey(),
                        "roles", userRoles == null ? List.of() : userRoles);
                if (ConditionEvaluator.eval(rule.getWhen(), vars)) {
                    buttons.add(rule.getButton());
                }
            }
        }
        return List.copyOf(buttons);
    }
}
