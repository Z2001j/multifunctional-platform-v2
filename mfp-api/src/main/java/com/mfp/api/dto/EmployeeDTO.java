package com.mfp.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 人员档案 DTO（服务间传输；展示规则：默认长工号，紧凑场景 姓名(短工号)）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeDTO {

    /** 平台人员 ID（11位，终身不变） */
    private String empId;
    /** 当前工号（数值） */
    private Long empNo;
    /** 8位展示格式 */
    private String empNoDisplay;
    /** 长工号 */
    private String longNo;
    /** 短工号 */
    private String shortNo;
    /** 姓名 */
    private String name;
    private String deptId;
    private String deptName;
    private String deptPath;
    private Long positionId;
    private String positionName;
    private String phone;
    private String email;
    /** WAIT_ASSIGN / ACTIVE / RESIGNED */
    private String status;
    /** 员工类型：1员工 2外部 */
    private String typeCode;
}
