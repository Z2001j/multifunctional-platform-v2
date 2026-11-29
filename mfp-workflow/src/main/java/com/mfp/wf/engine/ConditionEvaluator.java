package com.mfp.wf.engine;

import com.googlecode.aviator.AviatorEvaluator;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.wf.engine.model.ProcessModel;

import java.util.Map;

/**
 * 条件表达式求值（Aviator，变量 = 表单数据/实例状态）
 */
public class ConditionEvaluator {

    private ConditionEvaluator() {
    }

    public static boolean eval(String expr, Map<String, Object> vars) {
        if (expr == null || expr.isBlank()) {
            return true;
        }
        try {
            Object result = AviatorEvaluator.execute(expr, vars == null ? Map.of() : vars);
            return Boolean.TRUE.equals(result) || Boolean.parseBoolean(String.valueOf(result));
        } catch (Exception e) {
            throw new BizException(ErrorCode.W_DEF_INVALID, "条件表达式无法解析: " + expr);
        }
    }

    /** 发布校验用：表达式可解析性检查 */
    public static void validate(String expr) {
        if (expr == null || expr.isBlank()) return;
        try {
            AviatorEvaluator.validate(expr);
        } catch (Exception e) {
            throw new BizException(ErrorCode.W_DEF_INVALID, "条件表达式无法解析: " + expr + "（" + e.getMessage() + "）");
        }
    }
}
