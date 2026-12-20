package com.mfp.api.feign;

import com.mfp.api.dto.TaskRefDTO;
import com.mfp.common.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

/**
 * 流程域开放接口扩展：离职处理联动（FR-EMP-05）
 */
@FeignClient(name = "mfp-workflow", path = "/api/open/wf", contextId = "wfClient", configuration = InternalCallFeignConfig.class)
public interface WfClient {

    @GetMapping("/todo-count")
    R<Long> todoCount(@RequestParam("empId") String empId);

    /** 指定员工的全部待处理任务（待办） */
    @GetMapping("/pending-tasks")
    R<List<TaskRefDTO>> pendingTasks(@RequestParam("empId") String empId);

    /** 将 fromEmpId 的全部待办转交给 toEmpId（离职转交） */
    @PostMapping("/tasks/reassign")
    R<Integer> reassignTasks(@RequestBody Map<String, String> body);

    /** 终止（撤单）指定发起人的全部运行中实例（离职终止） */
    @PostMapping("/instances/terminate-by-initiator")
    R<Integer> terminateByInitiator(@RequestBody Map<String, String> body);

    /**
     * 本月概览统计：该员工本月发起的流程按状态分布
     * 返回 {initiated, completed, running}，口径为「本月我发起」
     */
    @GetMapping("/stats/month")
    R<Map<String, Long>> monthStats(@RequestParam("empId") String empId);
}
