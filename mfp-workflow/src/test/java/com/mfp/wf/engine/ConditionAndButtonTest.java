package com.mfp.wf.engine;

import com.mfp.wf.engine.model.ProcessModel;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 条件路由与按钮规则单测（FR-WF-01 网关条件 / FR-WF-11 按钮显隐）
 */
class ConditionAndButtonTest {

    @Test
    void condition_empty_always_true() {
        assertTrue(ConditionEvaluator.eval(null, Map.of()));
        assertTrue(ConditionEvaluator.eval("  ", Map.of()));
    }

    @Test
    void condition_amount_gateway() {
        // 采购流程网关：amount > 5000 → 财务审批
        Map<String, Object> big = Map.of("amount", 8000);
        Map<String, Object> small = Map.of("amount", 3000);
        assertTrue(ConditionEvaluator.eval("amount > 5000", big));
        assertFalse(ConditionEvaluator.eval("amount > 5000", small));
    }

    @Test
    void condition_invalid_expr_throws() {
        assertThrows(Exception.class, () -> ConditionEvaluator.eval("amount >", Map.of("amount", 1)));
    }

    @Test
    void condition_action_variable() {
        // 审批动作系统变量：__action 随本次推进注入，用于命中"通过/驳回"分支线
        assertTrue(ConditionEvaluator.eval("__action == \"REJECT\"", Map.of("__action", "REJECT")));
        assertFalse(ConditionEvaluator.eval("__action == \"REJECT\"", Map.of("__action", "AGREE")));
        assertTrue(ConditionEvaluator.eval("__action == \"AGREE\"", Map.of("__action", "AGREE")));
        assertDoesNotThrow(() -> ConditionEvaluator.validate("__action == \"REJECT\""));
    }

    @Test
    void buttonRules_status_condition() {
        // 仅处理中展示催办按钮（FR-WF-11 显隐规则）
        ProcessModel.NodeDef node = new ProcessModel.NodeDef();
        node.setKey("approve1");
        node.setButtons(List.of("AGREE", "REJECT"));
        ProcessModel.ButtonRule rule = new ProcessModel.ButtonRule();
        rule.setButton("URGE");
        rule.setWhen("status == 'RUNNING'");
        node.setButtonRules(List.of(rule));

        List<String> running = ButtonRuleEvaluator.resolve(node, "RUNNING", List.of());
        assertEquals(List.of("AGREE", "REJECT", "URGE"), running);

        List<String> finished = ButtonRuleEvaluator.resolve(node, "COMPLETED", List.of());
        assertEquals(List.of("AGREE", "REJECT"), finished);
    }

    @Test
    void buttonRules_role_condition() {
        ProcessModel.NodeDef node = new ProcessModel.NodeDef();
        node.setKey("approve2");
        node.setButtons(List.of("AGREE"));
        ProcessModel.ButtonRule rule = new ProcessModel.ButtonRule();
        rule.setButton("TERMINATE");
        rule.setWhen("roles.ROLES?true:false");
        // roles 数组包含判断：用 Aviator 的 seq.contains
        rule.setWhen("include(roles, 'WF_ADMIN')");
        node.setButtonRules(List.of(rule));

        assertTrue(ButtonRuleEvaluator.resolve(node, "RUNNING", List.of("WF_ADMIN")).contains("TERMINATE"));
        assertFalse(ButtonRuleEvaluator.resolve(node, "RUNNING", List.of("STAFF")).contains("TERMINATE"));
    }
}
