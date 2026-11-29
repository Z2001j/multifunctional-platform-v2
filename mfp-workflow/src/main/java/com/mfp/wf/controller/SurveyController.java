package com.mfp.wf.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.mfp.common.PageResult;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.wf.service.SurveyService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 问卷管理（FR-WF-05）
 */
@RestController
@RequestMapping("/api/web/wf/surveys")
@RequiredArgsConstructor
public class SurveyController {

    private final SurveyService surveyService;

    @Data
    public static class SendReq {
        private Long formId;
        private String title;
        private List<String> targets;
        private LocalDateTime deadline;
        private boolean anonymous;
    }

    @PostMapping("/send")
    @Audit(module = "流程管理", action = "发送问卷", key = "req.title")
    public R<Map<String, Object>> send(@RequestBody SendReq req) {
        return R.ok(surveyService.send(req.getFormId(), req.getTitle(), req.getTargets(),
                req.getDeadline(), req.isAnonymous(), StpUtil.getLoginIdAsString()));
    }

    @GetMapping
    public R<PageResult<Map<String, Object>>> list(@RequestParam(defaultValue = "1") int pageNum,
                                                   @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(surveyService.list(pageNum, pageSize));
    }

    @GetMapping("/{instanceId}/statistics")
    public R<Map<String, Object>> statistics(@PathVariable String instanceId) {
        return R.ok(surveyService.statistics(instanceId));
    }
}
