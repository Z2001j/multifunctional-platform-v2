package com.mfp.wf.engine;

import com.mfp.wf.engine.model.ProcessModel.FieldPermDef;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 字段级权限评估器单测（FR-WF-12 安全红线：服务端唯一可信执行点）
 */
class FieldPermissionEvaluatorTest {

    private final FieldPermissionEvaluator.UserRelation initiator =
            new FieldPermissionEvaluator.UserRelation(true, false, false, List.of("STAFF"));
    private final FieldPermissionEvaluator.UserRelation currentAssignee =
            new FieldPermissionEvaluator.UserRelation(false, true, false, List.of("DEPT_ADMIN"));
    private final FieldPermissionEvaluator.UserRelation outsider =
            new FieldPermissionEvaluator.UserRelation(false, false, false, List.of("STAFF"));
    private final FieldPermissionEvaluator.UserRelation financeRole =
            new FieldPermissionEvaluator.UserRelation(false, false, false, List.of("FINANCE"));

    @Test
    void view_default_all() {
        // 无配置 → 全部可见
        assertTrue(FieldPermissionEvaluator.canView(null, outsider));
        assertTrue(FieldPermissionEvaluator.canView(new FieldPermDef(), outsider));
    }

    @Test
    void view_related() {
        FieldPermDef perm = new FieldPermDef();
        perm.setView("related");
        assertTrue(FieldPermissionEvaluator.canView(perm, initiator));
        assertTrue(FieldPermissionEvaluator.canView(perm, currentAssignee));
        // 历史处理人也可见
        FieldPermissionEvaluator.UserRelation historical =
                new FieldPermissionEvaluator.UserRelation(false, false, true, List.of("STAFF"));
        assertTrue(FieldPermissionEvaluator.canView(perm, historical));
        assertFalse(FieldPermissionEvaluator.canView(perm, outsider));
    }

    @Test
    void view_role() {
        FieldPermDef perm = new FieldPermDef();
        perm.setView("role:FINANCE");
        assertTrue(FieldPermissionEvaluator.canView(perm, financeRole));
        assertFalse(FieldPermissionEvaluator.canView(perm, outsider));
    }

    @Test
    void view_never_and_unknown_rule_fail_closed() {
        FieldPermDef never = new FieldPermDef();
        never.setView("never");
        assertFalse(FieldPermissionEvaluator.canView(never, initiator));
        // 未知规则默认收紧（fail-closed）
        FieldPermDef unknown = new FieldPermDef();
        unknown.setView("weird-rule");
        assertFalse(FieldPermissionEvaluator.canView(unknown, initiator));
    }

    @Test
    void filterForView_strips_unauthorized_keys() {
        Map<String, FieldPermDef> perms = Map.of(
                "amount", perm("related", "related"),
                "title", perm("all", "all"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", "采购服务器");
        data.put("amount", 8000);

        Map<String, Object> forOutsider = FieldPermissionEvaluator.filterForView(perms, data, outsider);
        // 安全红线：未授权字段不出现在响应 JSON 中（而非仅前端隐藏）
        assertFalse(forOutsider.containsKey("amount"), "无权字段必须从响应中剔除");
        assertTrue(forOutsider.containsKey("title"));

        Map<String, Object> forAssignee = FieldPermissionEvaluator.filterForView(perms, data, currentAssignee);
        assertTrue(forAssignee.containsKey("amount"));
    }

    @Test
    void filterForEdit_strops_unauthorized_writes() {
        Map<String, FieldPermDef> perms = Map.of(
                "amount", perm("related", "related"),
                "opinion", perm("all", "all"));
        Map<String, Object> incoming = new LinkedHashMap<>();
        incoming.put("amount", 99999);
        incoming.put("opinion", "同意");

        Set<String> dropped = Set.of(); // placeholder
        java.util.HashSet<String> droppedKeys = new java.util.HashSet<>();
        Map<String, Object> filtered = FieldPermissionEvaluator.filterForEdit(perms, incoming, outsider, droppedKeys);
        assertFalse(filtered.containsKey("amount"), "无编辑权限字段必须被服务端忽略");
        assertTrue(filtered.containsKey("opinion"));
        assertTrue(droppedKeys.contains("amount"));
    }

    @Test
    void edit_related() {
        FieldPermDef perm = new FieldPermDef();
        perm.setEdit("related");
        assertTrue(FieldPermissionEvaluator.canEdit(perm, initiator));
        assertFalse(FieldPermissionEvaluator.canEdit(perm, outsider));
    }

    private FieldPermDef perm(String view, String edit) {
        FieldPermDef p = new FieldPermDef();
        p.setView(view);
        p.setEdit(edit);
        return p;
    }
}
