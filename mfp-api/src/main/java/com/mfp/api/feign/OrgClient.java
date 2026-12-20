package com.mfp.api.feign;

import com.mfp.api.dto.DepartmentDTO;
import com.mfp.api.dto.EmployeeDTO;
import com.mfp.common.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 组织域开放接口（mfp-org 提供，供 workflow/portal 等服务调用）
 */
@FeignClient(name = "mfp-org", path = "/api/open/org", contextId = "orgClient", configuration = InternalCallFeignConfig.class)
public interface OrgClient {

    /** 按平台人员 ID 查询人员档案 */
    @GetMapping("/employees/{empId}")
    R<EmployeeDTO> getEmployee(@PathVariable("empId") String empId);

    /** 人员选择器：姓名拼音/工号/长短工号/手机号模糊 */
    @GetMapping("/users/search")
    R<List<EmployeeDTO>> searchUsers(@RequestParam("keyword") String keyword,
                                     @RequestParam(value = "limit", defaultValue = "20") int limit);

    /** 全量部门树 */
    @GetMapping("/departments/tree")
    R<List<DepartmentDTO>> departmentTree();

    /** 批量按 ID 查询人员（处理人解析、通讯录等场景） */
    @GetMapping("/employees/batch")
    R<List<EmployeeDTO>> batchEmployees(@RequestParam("empIds") List<String> empIds);

    /** 群组解析成员（RULE 群组实时圈选；处理人=指定群组） */
    @GetMapping("/groups/{id}/resolve")
    R<List<String>> groupMembers(@PathVariable("id") Long groupId);
}
