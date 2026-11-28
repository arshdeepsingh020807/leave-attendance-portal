package com.leavedesk.attendance.record.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.domain.AttendanceRecord;
import com.leavedesk.attendance.record.domain.AttendanceSource;
import com.leavedesk.attendance.record.domain.AttendanceStatus;
import com.leavedesk.attendance.record.domain.DayStatus;
import com.leavedesk.attendance.record.domain.RecordState;
import com.leavedesk.attendance.record.repo.AttendanceEmployeeRepository;
import com.leavedesk.attendance.record.repo.AttendanceRecordRepository;
import com.leavedesk.attendance.record.service.AttendanceRecorder.Locked;
import com.leavedesk.attendance.record.service.AttendanceViews.AttendanceRow;
import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.employee.Employee;
import com.leavedesk.notification.NotificationService;
import com.leavedesk.notification.NotificationType;

/** The HR attendance register: search every record, add a missing day and edit an existing one. */
@Service
public class AttendanceAdminService {

    private static final Map<String, String> SORTABLE =
            Map.of("workDate", "workDate", "employee", "employee.lastName");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("workDate"));
    /** Keeps pages stable: same-date rows by employee name, then by id. */
    private static final Sort TIE_BREAK = Sort.by("employee.lastName", "employee.firstName", "id");

    private final AttendanceRecordRepository records;
    private final AttendanceEmployeeRepository employees;
    private final AttendanceRecorder recorder;
    private final AuditService audit;
    private final NotificationService notifications;
    private final OrgTime time;

    public AttendanceAdminService(AttendanceRecordRepository records, AttendanceEmployeeRepository employees,
            AttendanceRecorder recorder, AuditService audit, NotificationService notifications, OrgTime time) {
        this.records = records;
        this.employees = employees;
        this.recorder = recorder;
        this.audit = audit;
        this.notifications = notifications;
        this.time = time;
    }

    /** Search filters; every field is optional. Status accepts the statuses a stored record can have. */
    public record Filter(LocalDate from, LocalDate to, Long employeeId, Long departmentId, DayStatus status,
            Boolean late) {
    }

    @Transactional(readOnly = true)
    public PageResponse<AttendanceRow> search(Filter filter, PageQuery query) {
        LocalDate today = time.today();
        ZoneId zone = time.zone();
        Pageable requested = query.toPageable(SORTABLE, DEFAULT_SORT);
        Pageable pageable = PageRequest.of(requested.getPageNumber(), requested.getPageSize(),
                requested.getSort().and(TIE_BREAK));
        return PageResponse.of(records.findAll(Specification.allOf(conditions(filter, today)), pageable),
                record -> AttendanceRow.of(record.getEmployee(), record.state(), today, zone));
    }

    private static List<Specification<AttendanceRecord>> conditions(Filter filter, LocalDate today) {
        List<Specification<AttendanceRecord>> conditions = new ArrayList<>();
        if (filter.from() != null) {
            conditions.add((r, q, cb) -> cb.greaterThanOrEqualTo(r.get("workDate"), filter.from()));
        }
        if (filter.to() != null) {
            conditions.add((r, q, cb) -> cb.lessThanOrEqualTo(r.get("workDate"), filter.to()));
        }
        if (filter.employeeId() != null) {
            conditions.add((r, q, cb) -> cb.equal(r.get("employee").get("id"), filter.employeeId()));
        }
        if (filter.departmentId() != null) {
            conditions.add((r, q, cb) -> cb.equal(r.get("employee").get("department").get("id"),
                    filter.departmentId()));
        }
        if (filter.late() != null) {
            conditions.add((r, q, cb) -> cb.equal(r.get("late"), filter.late()));
        }
        if (filter.status() != null) {
            conditions.add(statusCondition(filter.status(), today));
        }
        return conditions;
    }

    private static Specification<AttendanceRecord> statusCondition(DayStatus status, LocalDate today) {
        return switch (status) {
            case PRESENT, HALF_DAY, SHORT_DAY, WORKED_HOLIDAY ->
                    (r, q, cb) -> cb.equal(r.get("status"), AttendanceStatus.valueOf(status.name()));
            case MISSING_CHECKOUT -> (r, q, cb) -> cb.and(cb.isNull(r.get("checkOut")),
                    cb.lessThan(r.get("workDate"), today));
            case IN_PROGRESS -> (r, q, cb) -> cb.and(cb.isNull(r.get("checkOut")), cb.equal(r.get("workDate"), today));
            default -> throw new ApiException(ErrorCode.VALIDATION_FAILED, "Filter by PRESENT, HALF_DAY, SHORT_DAY, "
                    + "WORKED_HOLIDAY, MISSING_CHECKOUT or IN_PROGRESS; other statuses have no stored record.");
        };
    }

    /** Adds a complete day for an employee who has no record on that date. */
    @Transactional
    public AttendanceRow create(AuthenticatedUser actor, long employeeId, LocalDate workDate, LocalTime checkIn,
            LocalTime checkOut, String reason) {
        requireNotSelf(actor, employeeId);
        Employee employee = employees.findWithSchedule(employeeId).orElseThrow(() -> ApiException.notFound("Employee"));
        if (workDate.isBefore(employee.getJoiningDate())) {
            throw ApiException.rule("The work date is before the employee's joining date.");
        }
        Locked locked = recorder.lockOrCreate(employeeId, workDate, recorder.at(workDate, checkIn),
                AttendanceSource.HR);
        if (!locked.created()) {
            throw new ApiException(ErrorCode.DUPLICATE,
                    "An attendance record already exists for this date. Edit it instead.");
        }
        return save(employee, locked, checkIn, checkOut, reason, "ATTENDANCE_CREATED", "added");
    }

    @Transactional
    public AttendanceRow update(AuthenticatedUser actor, long recordId, LocalTime checkIn, LocalTime checkOut,
            String reason, int version) {
        AttendanceRecord record = records.findByIdForUpdate(recordId)
                .orElseThrow(() -> ApiException.notFound("Attendance record"));
        requireNotSelf(actor, record.getEmployee().getId());
        if (record.getVersion() != version) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        Employee employee = employees.findWithSchedule(record.getEmployee().getId()).orElseThrow();
        return save(employee, new Locked(record, record.state()), checkIn, checkOut, reason, "ATTENDANCE_UPDATED",
                "updated");
    }

    private AttendanceRow save(Employee employee, Locked locked, LocalTime checkIn, LocalTime checkOut,
            String reason, String action, String verb) {
        LocalDate workDate = locked.record().getWorkDate();
        ZoneId zone = time.zone();
        RecordState after = recorder.write(employee, locked.record(), recorder.at(workDate, checkIn),
                recorder.at(workDate, checkOut), AttendanceSource.HR);
        Map<String, Object> afterData = after.auditData(zone);
        afterData.put("reason", reason);
        audit.record(AuditCategory.ATTENDANCE, action, "AttendanceRecord", after.id(),
                "HR " + verb + " attendance of " + employee.getFullName() + " for " + NoticeText.date(workDate),
                locked.created() ? null : locked.before().auditData(zone), afterData);
        notifications.notify(employee.getUser().getId(), NotificationType.ATTENDANCE_UPDATED,
                "Your attendance was " + verb,
                "HR " + verb + " your attendance for " + NoticeText.date(workDate) + ". Reason: "
                        + NoticeText.quote(reason),
                "/attendance", "attendance:" + after.id() + ":v" + after.version() + ":HR");
        return AttendanceRow.of(employee, after, time.today(), zone);
    }

    private static void requireNotSelf(AuthenticatedUser actor, long employeeId) {
        if (actor.employeeId() == employeeId) {
            throw new ApiException(ErrorCode.SELF_APPROVAL, "You cannot change your own attendance.");
        }
    }
}
