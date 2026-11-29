package com.mfp.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MeResp {

    private String empId;
    private String name;
    private String longNo;
    private String shortNo;
    private String deptName;
    private String positionName;
    private String phone;
    private String email;
    private boolean needChangePwd;
    private List<String> roles;
    private List<String> perms;
    private List<MenuNode> menus;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MenuNode {
        private Long id;
        private String code;
        private String name;
        private String path;
        private Integer sortNo;
        private List<MenuNode> children;
    }
}
