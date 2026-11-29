package com.mfp.api.feign;

import com.mfp.common.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 流程域开放接口（mfp-workflow 提供，供 portal 组件数据等调用）
 */
@FeignClient(name = "mfp-workflow", path = "/api/open/wf", contextId = "wfClient")
public interface WfClient {

    /** 用户待办数量（工作台组件） */
    @GetMapping("/todo-count")
    R<Long> todoCount(@RequestParam("empId") String empId);
}
