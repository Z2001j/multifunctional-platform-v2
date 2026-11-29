package com.mfp.wf.engine;

import com.mfp.wf.engine.model.ProcessModel.FieldPermDef;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 字段级权限评估器（FR-WF-12 安全红线）：
 * 服务端为唯一可信执行点 —— 读取路径裁剪响应字段，写入路径过滤无权编辑字段，导出同读取路径。
 *
 * 规则取值：all=所有人 / related=发起人与当前及历史处理人与抄送 / role:XXX=指定角色 / never=不可见
 */
public final class FieldPermissionEvaluator {

    private FieldPermissionEvaluator() {
    }

    /** 用户与实例的关系 */
    public record UserRelation(boolean initiator, boolean currentAssignee,
                               boolean historicalAssignee, List<String> roles) {
        public boolean related() {
            return initiator || currentAssignee || historicalAssignee;
        }
    }

    /** 是否可见（view 规则） */
    public static boolean canView(FieldPermDef perm, UserRelation rel) {
        if (perm == null || perm.getView() == null || "all".equals(perm.getView())) {
            return true;
        }
        return match(perm.getView(), rel);
    }

    /** 是否可编辑（edit 规则） */
    public static boolean canEdit(FieldPermDef perm, UserRelation rel) {
        if (perm == null || perm.getEdit() == null || "all".equals(perm.getEdit())) {
            return true;
        }
        return match(perm.getEdit(), rel);
    }

    private static boolean match(String rule, UserRelation rel) {
        if ("never".equals(rule)) return false;
        if ("related".equals(rule)) return rel.related();
        if (rule.startsWith("role:")) {
            String role = rule.substring(5);
            return rel.roles() != null && rel.roles().contains(role);
        }
        // 未知规则：默认收紧（不可见/不可编辑），宁可错杀不越权
        return false;
    }

    /**
     * 读取裁剪：返回剔除未授权字段后的数据副本（未授权字段不出现在响应 JSON 中）
     */
    public static Map<String, Object> filterForView(Map<String, FieldPermDef> perms,
                                                    Map<String, Object> data, UserRelation rel) {
        if (data == null) return Map.of();
        if (perms == null || perms.isEmpty()) return data;
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        for (var e : data.entrySet()) {
            FieldPermDef perm = perms.get(e.getKey());
            if (canView(perm, rel)) {
                result.put(e.getKey(), e.getValue());
            }
        }
        return result;
    }

    /**
     * 写入过滤：仅保留当前用户有权编辑的字段（服务端忽略越权提交，并返回被剔除的键）
     */
    public static Map<String, Object> filterForEdit(Map<String, FieldPermDef> perms,
                                                    Map<String, Object> data, UserRelation rel,
                                                    Set<String> droppedKeysOut) {
        if (data == null) return Map.of();
        if (perms == null || perms.isEmpty()) return data;
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        for (var e : data.entrySet()) {
            FieldPermDef perm = perms.get(e.getKey());
            if (canEdit(perm, rel)) {
                result.put(e.getKey(), e.getValue());
            } else if (droppedKeysOut != null) {
                droppedKeysOut.add(e.getKey());
            }
        }
        return result;
    }
}
