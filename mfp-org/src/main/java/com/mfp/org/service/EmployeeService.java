package com.mfp.org.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mfp.api.event.OrgEvent;
import com.mfp.api.feign.WfClient;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.id.EmpNoUtil;
import com.mfp.common.id.PinyinUtil;
import com.mfp.common.id.PersonIdUtil;
import com.mfp.common.json.JsonUtil;
import com.mfp.common.PageResult;
import com.mfp.org.entity.*;
import com.mfp.org.kafka.KafkaPublishers;
import com.mfp.org.mapper.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 员工档案服务（FR-EMP）：录入（工号体系自动生成）/修改/换工号/转岗/离职
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeService {

    private final EmployeeMapper employeeMapper;
    private final EmpNoHistoryMapper noHistoryMapper;
    private final TransferLogMapper transferLogMapper;
    private final SeqMapper seqMapper;
    private final KafkaPublishers publishers;
    private final DepartmentService departmentService;
    private final PositionService positionService;
    private final WfClient wfClient;

    // ────────────── 录入（FR-EMP-01） ──────────────
    @Transactional
    public Map<String, Object> create(Employee req, String operator) {
        if (req.getName() == null || req.getName().isBlank()) {
            throw new BizException(ErrorCode.O_NAME_EMPTY);
        }
        checkPhoneEmailUnique(req.getPhone(), req.getEmail(), null);

        // 工号体系生成：全局序列逐个递增、永不复用（需求方确认）→ 短工号天然唯一
        long empNo = seqMapper.nextEmpNo();
        String empId = PersonIdUtil.employee(seqMapper.nextPersonId());
        String pinyin = PinyinUtil.namePinyin(req.getName());
        String longNo = PinyinUtil.longNo(req.getName(), empNo);
        String shortNo = PinyinUtil.shortNo(req.getName(), empNo);

        Employee emp = new Employee();
        emp.setId(empId);
        emp.setEmpNo(empNo);
        emp.setLongNo(longNo);
        emp.setShortNo(shortNo);
        emp.setName(req.getName());
        emp.setNamePinyin(pinyin);
        emp.setBirthDate(req.getBirthDate());
        emp.setAddress(req.getAddress());
        emp.setPhone(req.getPhone());
        emp.setEmail(req.getEmail());
        emp.setDeptId(req.getDeptId());
        emp.setPositionId(req.getPositionId());
        emp.setHireDate(req.getHireDate() == null ? LocalDate.now() : req.getHireDate());
        emp.setStatus(req.getDeptId() != null ? "ACTIVE" : "WAIT_ASSIGN");
        emp.setTypeCode(PersonIdUtil.TYPE_EMPLOYEE);
        emp.setCreatedBy(operator);
        emp.setUpdatedBy(operator);
        employeeMapper.insert(emp);

        publishers.publishOrgEvent(new OrgEvent(OrgEvent.EMP_CREATED, empId,
                JsonUtil.toJson(Map.of("shortNo", shortNo))));

        String initPassword = shortNo + "!";
        return Map.of(
                "empId", empId,
                "empNoDisplay", EmpNoUtil.display(empNo),
                "longNo", longNo,
                "shortNo", shortNo,
                "initPassword", initPassword,
                "status", emp.getStatus()
        );
    }

    // ────────────── 修改（FR-EMP-02） ──────────────
    @Transactional
    public Employee update(String empId, Employee req, String operator) {
        Employee emp = requireEmployee(empId);
        if (req.getPhone() != null || req.getEmail() != null) {
            checkPhoneEmailUnique(req.getPhone(), req.getEmail(), empId);
        }
        if (req.getBirthDate() != null) emp.setBirthDate(req.getBirthDate());
        if (req.getAddress() != null) emp.setAddress(req.getAddress());
        if (req.getPhone() != null) emp.setPhone(req.getPhone());
        if (req.getEmail() != null) emp.setEmail(req.getEmail());
        if (req.getDeptId() != null) emp.setDeptId(req.getDeptId());
        if (req.getPositionId() != null) emp.setPositionId(req.getPositionId());
        if (req.getHireDate() != null) emp.setHireDate(req.getHireDate());
        if (emp.getStatus().equals("WAIT_ASSIGN") && emp.getDeptId() != null) {
            emp.setStatus("ACTIVE");  // 待分配 → 分配部门岗位后激活
        }
        emp.setUpdatedBy(operator);
        emp.setUpdatedAt(LocalDateTime.now());
        employeeMapper.updateById(emp);
        return decorate(emp);
    }

    /** 姓名修改（二次确认由前端完成）：重算拼音/长工号/短工号，账号名同步更新 */
    @Transactional
    public Employee changeName(String empId, String newName, String operator) {
        Employee emp = requireEmployee(empId);
        String pinyin = PinyinUtil.namePinyin(newName);
        String longNo = PinyinUtil.longNo(newName, emp.getEmpNo());
        String shortNo = PinyinUtil.shortNo(newName, emp.getEmpNo());

        saveNoHistory(emp, emp.getEmpNo(), emp.getEmpNo(),
                emp.getLongNo(), longNo, emp.getShortNo(), shortNo, "姓名变更", operator, null);

        emp.setName(newName);
        emp.setNamePinyin(pinyin);
        emp.setLongNo(longNo);
        emp.setShortNo(shortNo);
        emp.setUpdatedBy(operator);
        employeeMapper.updateById(emp);

        publishers.publishOrgEvent(new OrgEvent(OrgEvent.EMP_NO_CHANGED, empId,
                JsonUtil.toJson(Map.of("newShortNo", shortNo, "reason", "姓名变更"))));
        return emp;
    }

    // ────────────── 换工号（FR-EMP-03，单个） ──────────────
    @Transactional
    public Map<String, Object> changeNo(String empId, Long newEmpNo, String reason, String operator) {
        Employee emp = requireEmployee(empId);
        if (!"ACTIVE".equals(emp.getStatus())) {
            throw new BizException(ErrorCode.O_EMP_RESIGNED, "仅在职员工可换工号");
        }
        long target = newEmpNo == null ? seqMapper.nextEmpNo() : newEmpNo;
        EmpNoUtil.parse(EmpNoUtil.display(target)); // 范围校验
        if (newEmpNo != null) {
            Long exists = employeeMapper.selectCount(new LambdaQueryWrapper<Employee>()
                    .eq(Employee::getEmpNo, target).ne(Employee::getId, empId));
            if (exists != null && exists > 0) {
                throw new BizException(ErrorCode.O_NEW_NO_OCCUPIED, "新工号 " + EmpNoUtil.display(target) + " 已被占用");
            }
        }
        String longNo = PinyinUtil.longNo(emp.getName(), target);
        String shortNo = PinyinUtil.shortNo(emp.getName(), target);

        saveNoHistory(emp, emp.getEmpNo(), target, emp.getLongNo(), longNo,
                emp.getShortNo(), shortNo, reason, operator, null);

        emp.setEmpNo(target);
        emp.setLongNo(longNo);
        emp.setShortNo(shortNo);
        emp.setUpdatedBy(operator);
        employeeMapper.updateById(emp);  // MP 乐观锁 version

        publishers.publishOrgEvent(new OrgEvent(OrgEvent.EMP_NO_CHANGED, empId,
                JsonUtil.toJson(Map.of("newShortNo", shortNo, "reason", reason))));
        return Map.of("empNoDisplay", EmpNoUtil.display(target), "longNo", longNo, "shortNo", shortNo);
    }

    void saveNoHistory(Employee emp, long oldNo, long newNo, String oldLong, String newLong,
                       String oldShort, String newShort, String reason, String operator, String batchNo) {
        EmpNoHistory h = new EmpNoHistory();
        h.setEmpId(emp.getId());
        h.setOldEmpNo(oldNo);
        h.setNewEmpNo(newNo);
        h.setOldLongNo(oldLong);
        h.setNewLongNo(newLong);
        h.setOldShortNo(oldShort);
        h.setNewShortNo(newShort);
        h.setReason(reason);
        h.setOperatorId(operator);
        h.setBatchNo(batchNo);
        h.setCreatedAt(LocalDateTime.now());
        noHistoryMapper.insert(h);
    }

    // ────────────── 转岗（FR-EMP-06） ──────────────
    @Transactional
    public Employee transfer(String empId, Long newDeptId, Long newPositionId,
                             LocalDate effectiveDate, String operator) {
        Employee emp = requireEmployee(empId);
        if (!"ACTIVE".equals(emp.getStatus())) {
            throw new BizException(ErrorCode.O_EMP_RESIGNED);
        }
        TransferLog tl = new TransferLog();
        tl.setEmpId(empId);
        tl.setOldDeptId(emp.getDeptId());
        tl.setNewDeptId(newDeptId);
        tl.setOldPositionId(emp.getPositionId());
        tl.setNewPositionId(newPositionId);
        tl.setEffectiveDate(effectiveDate == null ? LocalDate.now() : effectiveDate);
        tl.setOperatorId(operator);
        tl.setCreatedAt(LocalDateTime.now());
        transferLogMapper.insert(tl);

        emp.setDeptId(newDeptId);
        emp.setPositionId(newPositionId);
        emp.setUpdatedBy(operator);
        employeeMapper.updateById(emp);

        publishers.publishOrgEvent(new OrgEvent(OrgEvent.EMP_TRANSFERRED, empId, null));
        return decorate(emp);
    }

    // ────────────── 离职（FR-EMP-05） ──────────────
    /**
     * 该员工的未办结待办数。离职前预检用（前端据此决定是否要求选择处理方式），不会执行任何变更。
     * workflow 不可用时按 0 处理：不能因为预检失败把离职流程卡死，执行时同样会再查一次。
     */
    public long pendingTodoCount(String empId) {
        try {
            var resp = wfClient.todoCount(empId);
            if (resp != null && resp.isSuccess() && resp.getData() != null) {
                return resp.getData();
            }
        } catch (Exception e) {
            log.warn("查询待办数失败（workflow 不可用？），跳过检查: {}", e.getMessage());
        }
        return 0;
    }

    @Transactional
    public Employee resign(String empId, LocalDate leaveDate, String reason,
                           String taskPolicy, String targetEmpId, String operator) {
        Employee emp = requireEmployee(empId);
        if (!"ACTIVE".equals(emp.getStatus())) {
            throw new BizException(ErrorCode.O_EMP_RESIGNED, "该员工已离职");
        }
        // 未办结待办检查：未给处理方式时阻断（前端随后带策略重新提交）
        long pending = pendingTodoCount(empId);
        if (pending > 0 && (taskPolicy == null || taskPolicy.isBlank())) {
            throw new BizException(ErrorCode.O_HAS_RUNNING_TASK,
                    "该员工存在 " + pending + " 个未办结待办，请选择转交或终止");
        }

        emp.setStatus("RESIGNED");
        emp.setLeaveDate(leaveDate);
        emp.setLeaveReason(reason);
        emp.setUpdatedBy(operator);
        employeeMapper.updateById(emp);

        publishers.publishOrgEvent(new OrgEvent(OrgEvent.EMP_RESIGNED, empId,
                JsonUtil.toJson(Map.of("taskPolicy", taskPolicy == null ? "" : taskPolicy,
                        "targetEmpId", targetEmpId == null ? "" : targetEmpId))));
        return emp;
    }

    /** 撤销离职（误操作恢复） */
    @Transactional
    public Employee resignCancel(String empId, String operator) {
        Employee emp = requireEmployee(empId);
        if (!"RESIGNED".equals(emp.getStatus())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "该员工不是离职状态");
        }
        emp.setStatus("ACTIVE");
        emp.setLeaveDate(null);
        emp.setLeaveReason(null);
        emp.setUpdatedBy(operator);
        employeeMapper.updateById(emp);
        publishers.publishOrgEvent(new OrgEvent(OrgEvent.EMP_RESIGN_CANCELLED, empId, null));
        return emp;
    }

    // ────────────── 查询（FR-EMP-07） ──────────────
    public PageResult<Employee> page(String keyword, Long deptId, Long positionId,
                                     String status, int pageNum, int pageSize) {
        LambdaQueryWrapper<Employee> qw = new LambdaQueryWrapper<Employee>()
                .eq(Employee::getDeleted, false)
                .orderByDesc(Employee::getEmpNo);
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim().toLowerCase();
            qw.and(w -> w.like(Employee::getName, keyword.trim())
                    .or().like(Employee::getNamePinyin, k)
                    .or().like(Employee::getLongNo, k)
                    .or().like(Employee::getShortNo, k)
                    .or().like(Employee::getPhone, keyword.trim()));
        }
        if (deptId != null) {
            Set<Long> deptIds = departmentService.subtreeIds(deptId);
            qw.in(Employee::getDeptId, deptIds);
        }
        if (positionId != null) qw.eq(Employee::getPositionId, positionId);
        if (status != null && !status.isBlank()) qw.eq(Employee::getStatus, status);

        Page<Employee> page = employeeMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        page.getRecords().forEach(this::decorate);
        return PageResult.of(page.getTotal(), pageNum, pageSize, page.getRecords());
    }

    public Employee detail(String empId) {
        return decorate(requireEmployee(empId));
    }

    /** 人员选择器/开放查询：按姓名拼音/工号/长短工号/手机号模糊 */
    public List<Employee> search(String keyword, int limit) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String k = keyword.trim().toLowerCase();
        return employeeMapper.selectList(new LambdaQueryWrapper<Employee>()
                        .eq(Employee::getDeleted, false)
                        .ne(Employee::getStatus, "RESIGNED")
                        .and(w -> w.like(Employee::getName, keyword.trim())
                                .or().like(Employee::getNamePinyin, k)
                                .or().like(Employee::getLongNo, k)
                                .or().like(Employee::getShortNo, k)
                                .or().like(Employee::getPhone, keyword.trim()))
                        .last("LIMIT " + Math.min(limit, 50)))
                .stream().map(this::decorate).toList();
    }

    public List<Employee> batch(List<String> empIds) {
        if (empIds == null || empIds.isEmpty()) return List.of();
        return employeeMapper.selectBatchIds(empIds).stream().map(this::decorate).toList();
    }

    public List<EmpNoHistory> noHistory(String empId) {
        return noHistoryMapper.selectList(new LambdaQueryWrapper<EmpNoHistory>()
                .eq(EmpNoHistory::getEmpId, empId).orderByDesc(EmpNoHistory::getId));
    }

    public List<TransferLog> transferHistory(String empId) {
        return transferLogMapper.selectList(new LambdaQueryWrapper<TransferLog>()
                .eq(TransferLog::getEmpId, empId).orderByDesc(TransferLog::getId));
    }

    // ────────────── 全公司记录（换工号管理 / 离职转岗 页面） ──────────────

    /** 换工号记录（单个 + 批量，最新在前），平台人员 ID 翻译为姓名 */
    public PageResult<Map<String, Object>> noChangeRecords(int pageNum, int pageSize) {
        Page<EmpNoHistory> page = noHistoryMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<EmpNoHistory>().orderByDesc(EmpNoHistory::getId));
        List<EmpNoHistory> rows = page.getRecords();
        Map<String, String> names = namesOf(idsOf(rows, EmpNoHistory::getEmpId, EmpNoHistory::getOperatorId));
        List<Map<String, Object>> list = rows.stream().map(h -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", h.getId());
            m.put("empId", h.getEmpId());
            m.put("empName", names.get(h.getEmpId()));
            m.put("oldEmpNo", h.getOldEmpNo());
            m.put("newEmpNo", h.getNewEmpNo());
            m.put("oldLongNo", h.getOldLongNo());
            m.put("newLongNo", h.getNewLongNo());
            m.put("oldShortNo", h.getOldShortNo());
            m.put("newShortNo", h.getNewShortNo());
            m.put("reason", h.getReason());
            m.put("batchNo", h.getBatchNo());
            m.put("operatorId", h.getOperatorId());
            m.put("operatorName", names.get(h.getOperatorId()));
            m.put("createdAt", h.getCreatedAt());
            return m;
        }).toList();
        return PageResult.of(page.getTotal(), pageNum, pageSize, list);
    }

    /** 转岗/离职记录（最新在前），翻译姓名、新旧部门与岗位名称 */
    public PageResult<Map<String, Object>> transferRecords(int pageNum, int pageSize) {
        Page<TransferLog> page = transferLogMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<TransferLog>().orderByDesc(TransferLog::getId));
        List<TransferLog> rows = page.getRecords();
        Map<String, String> names = namesOf(idsOf(rows, TransferLog::getEmpId, TransferLog::getOperatorId));
        Map<Long, String> deptNames = new HashMap<>();
        departmentService.all().forEach(d -> deptNames.put(d.getId(), d.getName()));
        Map<Long, String> positionNames = new HashMap<>();
        positionService.all().forEach(p -> positionNames.put(p.getId(), p.getName()));
        List<Map<String, Object>> list = rows.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", t.getId());
            m.put("empId", t.getEmpId());
            m.put("empName", names.get(t.getEmpId()));
            m.put("oldDeptId", t.getOldDeptId());
            m.put("oldDeptName", deptNames.get(t.getOldDeptId()));
            m.put("newDeptId", t.getNewDeptId());
            m.put("newDeptName", deptNames.get(t.getNewDeptId()));
            m.put("oldPositionId", t.getOldPositionId());
            m.put("oldPositionName", positionNames.get(t.getOldPositionId()));
            m.put("newPositionId", t.getNewPositionId());
            m.put("newPositionName", positionNames.get(t.getNewPositionId()));
            m.put("effectiveDate", t.getEffectiveDate());
            m.put("operatorId", t.getOperatorId());
            m.put("operatorName", names.get(t.getOperatorId()));
            m.put("createdAt", t.getCreatedAt());
            return m;
        }).toList();
        return PageResult.of(page.getTotal(), pageNum, pageSize, list);
    }

    /** 批量取人员姓名（页面把平台人员 ID 显示成姓名用）；已删除/不存在的 ID 不会出现在结果里 */
    public Map<String, String> namesOf(List<String> empIds) {
        List<String> ids = empIds == null ? List.of()
                : empIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return new HashMap<>();
        Map<String, String> names = new HashMap<>();
        for (Employee e : employeeMapper.selectBatchIds(ids)) {
            names.put(e.getId(), e.getName());
        }
        return names;
    }

    @SafeVarargs
    private static <T> List<String> idsOf(List<T> rows, java.util.function.Function<T, String>... getters) {
        List<String> ids = new ArrayList<>();
        for (T row : rows) {
            for (java.util.function.Function<T, String> getter : getters) {
                ids.add(getter.apply(row));
            }
        }
        return ids;
    }

    public Employee requireEmployee(String empId) {
        Employee emp = employeeMapper.selectById(empId);
        if (emp == null || Boolean.TRUE.equals(emp.getDeleted())) {
            throw new BizException(ErrorCode.O_EMP_NOT_FOUND);
        }
        return emp;
    }

    private void checkPhoneEmailUnique(String phone, String email, String excludeEmpId) {
        if (phone != null && !phone.isBlank()) {
            var qw = new LambdaQueryWrapper<Employee>().eq(Employee::getPhone, phone.trim());
            if (excludeEmpId != null) qw.ne(Employee::getId, excludeEmpId);
            if (employeeMapper.selectCount(qw) > 0) throw new BizException(ErrorCode.O_PHONE_OCCUPIED);
        }
        if (email != null && !email.isBlank()) {
            var qw = new LambdaQueryWrapper<Employee>().eq(Employee::getEmail, email.trim());
            if (excludeEmpId != null) qw.ne(Employee::getId, excludeEmpId);
            if (employeeMapper.selectCount(qw) > 0) throw new BizException(ErrorCode.O_EMAIL_OCCUPIED);
        }
    }

    /** 装饰部门/岗位名称 */
    public Employee decorate(Employee emp) {
        if (emp.getDeptId() != null) {
            Department d = departmentService.byId(emp.getDeptId());
            if (d != null) {
                emp.setDeptName(d.getName());
                emp.setDeptPath(d.getPath());
            }
        }
        if (emp.getPositionId() != null) {
            Position p = positionService.byId(emp.getPositionId());
            if (p != null) emp.setPositionName(p.getName());
        }
        return emp;
    }

    public String currentOperator() {
        try {
            return StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "system";
        }
    }
}
