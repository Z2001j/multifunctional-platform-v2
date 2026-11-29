package com.mfp.wf.engine;

import com.mfp.api.feign.AuthClient;
import com.mfp.api.feign.OrgClient;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.wf.engine.model.ProcessModel.AssigneeDef;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 处理人解析链（FR-WF-10）：
 * FIXED_USER 固定人员 / FORM_FIELD 表单人员 / ROLE 指定角色 / GROUP 指定群组 /
 * CONDITION 条件匹配（expr 满足时按 then 解析）/ INITIATOR 发起人本人
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AssigneeResolver {

    private final AuthClient authClient;
    private final OrgClient orgClient;

    public List<String> resolve(AssigneeDef def, ResolveContext ctx) {
        if (def == null) {
            throw new BizException(ErrorCode.W_NODE_CONFIG_MISSING, "节点未配置处理人");
        }
        LinkedHashSet<String> result = new LinkedHashSet<>();
        resolveInto(def, ctx, result, 0);
        return new ArrayList<>(result);
    }

    private void resolveInto(AssigneeDef def, ResolveContext ctx, Set<String> out, int depth) {
        if (def == null || depth > 3) return; // 条件嵌套上限，防环
        switch (def.getType()) {
            case "FIXED_USER" -> {
                if (def.getValue() != null && !def.getValue().isBlank()) {
                    out.add(def.getValue().trim());
                }
            }
            case "FORM_FIELD" -> {
                Object v = ctx.formData() == null ? null : ctx.formData().get(def.getValue());
                if (v instanceof List<?> list) {
                    list.forEach(x -> out.add(String.valueOf(x)));
                } else if (v != null && !String.valueOf(v).isBlank()) {
                    out.add(String.valueOf(v));
                }
            }
            case "ROLE" -> {
                try {
                    var resp = authClient.usersOfRole(def.getValue());
                    if (resp.isSuccess() && resp.getData() != null) out.addAll(resp.getData());
                } catch (Exception e) {
                    log.warn("角色处理人解析失败({}): {}", def.getValue(), e.getMessage());
                }
            }
            case "GROUP" -> {
                try {
                    var resp = orgClient.groupMembers(Long.valueOf(def.getValue()));
                    if (resp.isSuccess() && resp.getData() != null) out.addAll(resp.getData());
                } catch (Exception e) {
                    log.warn("群组处理人解析失败({}): {}", def.getValue(), e.getMessage());
                }
            }
            case "CONDITION" -> {
                if (ConditionEvaluator.eval(def.getExpr(), ctx.formData())) {
                    resolveInto(def.getThen(), ctx, out, depth + 1);
                }
            }
            case "INITIATOR" -> out.add(ctx.initiatorId());
            default -> throw new BizException(ErrorCode.W_DEF_INVALID,
                    "未知处理人类型: " + def.getType());
        }
    }

    public record ResolveContext(String initiatorId, Map<String, Object> formData) {
    }
}
