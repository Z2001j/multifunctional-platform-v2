package com.mfp.common;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 错误码分段：A-认证 O-组织 W-流程 P-门户 M-消息 S-系统 9-通用
 */
@Getter
@AllArgsConstructor
public enum ErrorCode {

    // ── 通用 9xxxx ──
    PARAM_ERROR(90001, "参数错误"),
    NOT_FOUND(90002, "资源不存在"),
    CONFLICT(90003, "数据冲突，请刷新后重试"),
    INTERNAL_ERROR(95000, "系统内部错误"),

    // ── 认证 Axxxx ──
    A_PASSWORD_WRONG(10001, "密码错误"),
    A_ACCOUNT_LOCKED(10002, "失败次数过多，账号已锁定"),
    A_NOT_LOGIN(10003, "未登录或会话已过期"),
    A_NO_PERMISSION(10004, "无权限执行该操作"),
    A_NEED_CHANGE_PWD(10005, "首次登录需修改初始密码"),
    A_OLD_PWD_WRONG(10006, "旧密码不正确"),
    A_PWD_WEAK(10007, "新密码强度不足：至少8位且同时包含字母与数字"),

    // ── 组织 Oxxxx ──
    O_NEW_NO_OCCUPIED(20001, "新工号已被占用"),
    O_DEPT_TOO_DEEP(20002, "已达最大层级 8 层，无法再新增下级部门"),
    O_EMP_NOT_FOUND(20003, "员工不存在"),
    O_PHONE_OCCUPIED(20004, "手机号已被其他员工使用"),
    O_EMAIL_OCCUPIED(20005, "邮箱已被其他员工使用"),
    O_DEPT_HAS_CHILDREN(20006, "存在子部门，不能删除"),
    O_DEPT_HAS_MEMBERS(20007, "部门下存在成员，不能删除"),
    O_EMP_RESIGNED(20008, "员工已离职"),
    O_NAME_EMPTY(20009, "姓名为必填项"),
    O_HAS_RUNNING_TASK(20010, "该员工存在未办结流程单，请先选择处理方式"),

    // ── 流程 Wxxxx ──
    W_DEF_INVALID(30001, "流程定义校验未通过"),
    W_DEF_PUBLISHED_LOCKED(30002, "已发布的定义不可修改，请复制为新版本"),
    W_BUTTON_NOT_ALLOWED(30003, "当前操作不可用"),
    W_INSTANCE_FINISHED(30004, "流程单已办结或已作废"),
    W_RECALL_NOT_ALLOWED(30005, "撤回失败：下一节点任务已被处理"),
    W_TASK_NOT_FOUND(30006, "任务不存在或非当前处理人"),
    W_FORM_INVALID(30007, "表单校验未通过"),
    W_NODE_CONFIG_MISSING(30008, "节点配置不完整"),

    // ── 门户 / 消息 ──
    P_TEMPLATE_NOT_FOUND(40001, "布局模板不存在"),
    M_TEMPLATE_NOT_FOUND(50001, "消息模板不存在"),

    // ── 系统 Sxxxx ──
    S_ROLE_IN_USE(60001, "角色已分配用户，不可删除");

    private final int code;
    private final String message;
}
