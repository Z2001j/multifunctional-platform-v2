package com.mfp.org.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.mfp.api.dto.EmployeeDTO;
import com.mfp.common.PageResult;
import com.mfp.common.R;
import com.mfp.org.service.EmployeeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 面向页面的人员查询（需登录）。
 * 同能力的 /api/open/org/** 只给服务间调用，网关已不再对外转发，页面一律走这里。
 */
@RestController
@RequestMapping("/api/web/org")
@RequiredArgsConstructor
public class UserQueryController {

    private final EmployeeService employeeService;

    /** 人员选择器：姓名/拼音/工号/手机号模糊 */
    @GetMapping("/users/search")
    public R<List<EmployeeDTO>> search(@RequestParam String keyword,
                                       @RequestParam(defaultValue = "20") int limit) {
        return R.ok(employeeService.search(keyword, limit).stream().map(OrgOpenController::toDto).toList());
    }

    /** 批量取姓名：页面把平台人员 ID 显示成姓名 */
    @GetMapping("/users/names")
    public R<Map<String, String>> names(@RequestParam List<String> empIds) {
        return R.ok(employeeService.namesOf(empIds));
    }

    /** 换工号管理页：全公司换号记录 */
    @GetMapping("/change-no/records")
    @SaCheckPermission(value = {"emp:change-no", "emp:batch-change-no"}, mode = SaMode.OR)
    public R<PageResult<Map<String, Object>>> changeNoRecords(@RequestParam(defaultValue = "1") int pageNum,
                                                               @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(employeeService.noChangeRecords(pageNum, pageSize));
    }

    /** 离职转岗页：全公司转岗记录 */
    @GetMapping("/transfer/records")
    @SaCheckPermission(value = {"emp:transfer", "emp:resign"}, mode = SaMode.OR)
    public R<PageResult<Map<String, Object>>> transferRecords(@RequestParam(defaultValue = "1") int pageNum,
                                                               @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(employeeService.transferRecords(pageNum, pageSize));
    }
}
