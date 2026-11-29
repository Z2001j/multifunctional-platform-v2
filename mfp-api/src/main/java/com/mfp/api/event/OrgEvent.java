package com.mfp.api.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 组织域事件（Kafka mfp-org-event）：换号 → 踢出旧会话；离职 → 注销会话
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrgEvent {

    public static final String EMP_CREATED = "EMP_CREATED";
    public static final String EMP_NO_CHANGED = "EMP_NO_CHANGED";
    public static final String EMP_RESIGNED = "EMP_RESIGNED";
    public static final String EMP_RESIGN_CANCELLED = "EMP_RESIGN_CANCELLED";
    public static final String EMP_TRANSFERRED = "EMP_TRANSFERRED";
    public static final String IMPORT_EXECUTED = "IMPORT_EXECUTED";

    private String type;
    private String empId;
    /** 附加信息 JSON（如新短工号） */
    private String payload;
}
