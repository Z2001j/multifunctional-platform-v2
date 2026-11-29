package com.mfp.api.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 部门树节点 DTO
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DepartmentDTO {

    private Long id;
    private Long parentId;
    private String name;
    private String code;
    /** 物化路径 /1/5/23/ */
    private String path;
    private Integer level;
    private String managerId;
    private String managerName;
    private Integer sortNo;
    private String status;
    private String remark;
    private List<DepartmentDTO> children;
}
