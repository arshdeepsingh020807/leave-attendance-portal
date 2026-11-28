package com.leavedesk.attendance.correction.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.correction.domain.AttendanceCorrection;
import com.leavedesk.attendance.correction.domain.CorrectionStatus;
import com.leavedesk.attendance.correction.repo.AttendanceCorrectionRepository;
import com.leavedesk.attendance.correction.repo.CorrectionSettings;
import com.leavedesk.attendance.record.domain.AttendanceSource;
import com.leavedesk.attendance.record.domain.RecordState;
import com.leavedesk.attendance.record.repo.AttendanceEmployeeRepository;
import com.leavedesk.attendance.record.service.AttendanceRecorder;
import com.leavedesk.attendance.record.service.AttendanceRecorder.Locked;
import com.leavedesk.attendance.record.service.NoticeText;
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

/**
 * Attendance corrections: employees ask to set the times of a past day, and someone with ATTENDANCE_MANAGE other
 * than the requester approves or rejects. Approval writes the record through the shared attendance rules.
 */
@Service
public class CorrectionService {

    private static final Map<String, String> SORTABLE = Map.of("workDate", "workDate", "createdAt", "createdAt");
    private static final String LINK = "/attendance/corrections";

    private final AttendanceCorrectionRepository corrections;
    private final CorrectionSettings settings;
    private final AttendanceEmployeeRepository employees;
    private final AttendanceRecorder recorder;
    private final AuditService audit;
    private final NotificationService notifications;
    private final OrgTime time;

    public CorrectionService(AttendanceCorrectionRepository corrections, CorrectionSettings settings,
            AttendanceEmployeeRepository employees, AttendanceRecorder recorder, AuditService audit,
            NotificationService notifications, OrgTime time) {
        this.corrections = corrections;
        this.settings = settings;
        this.employees = employees;
        this.recorder = recorder;
        this.audit = audit;
        this.notifications = notifications;
        this.time = time;
    }

    /** One pending correction per date is enforced by the {@code uq_correction_pending} index (409 DUPLICATE). */
    @Transactional
    public CorrectionView submit(AuthenticatedUser user, LocalDate workDate, LocalTime checkIn, LocalTime checkOut,
            String reason) {
        Employee employee = employees.findWithSchedule(user.employeeId())
                .orElseThrow(() -> ApiException.notFound("Employee"));
        LocalDate today = time.today();
        if (!workDate.isBefore(today)) {
            throw ApiException.rule("Corrections are only for past days. Use check-in and check-out for today.");
        }
        int window = settings.windowDays();
        if (workDate.isBefore(today.minusDays(window))) {
            throw ApiException.rule("Corrections can only be requested for the last " + window + " days.");
        }
        if (workDate.isBefore(employee.getJoiningDate())) {
            throw ApiException.rule("The date is before your joining date.");
        }
        AttendanceCorrection correction = corrections.saveAndFlush(new AttendanceCorrection(employee, workDate,
                recorder.at(workDate, checkIn), recorder.at(workDate, checkOut), reason, time.now()));
        for (long reviewer : settings.reviewerUserIds(user.userId())) {
            notifications.notify(reviewer, NotificationType.CORRECTION_SUBMITTED, "Attendance correction to review",
                    employee.getFullName() + " asked to correct their attendance for " + NoticeText.date(workDate)
                            + " to " + checkIn + "–" + checkOut + ".",
                    LINK, "correction:" + correction.getId() + ":SUBMITTED:user:" + reviewer);
        }
        return CorrectionView.of(correction, time.zone());
    }

    @Transactional(readOnly = true)
    public PageResponse<CorrectionView> mine(AuthenticatedUser user, PageQuery query) {
        ZoneId zone = time.zone();
        return PageResponse.of(corrections.findByEmployeeId(user.employeeId(),
                query.toPageable(SORTABLE, Sort.by(Sort.Order.desc("workDate"), Sort.Order.desc("id")))),
                correction -> CorrectionView.of(correction, zone));
    }

    @Transactional(readOnly = true)
    public PageResponse<CorrectionView> queue(AuthenticatedUser user, CorrectionStatus status, PageQuery query) {
        ZoneId zone = time.zone();
        return PageResponse.of(corrections.findByStatusAndEmployeeIdNot(status, user.employeeId(),
                query.toPageable(SORTABLE, Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id")))),
                correction -> CorrectionView.of(correction, zone));
    }

    /** Creates the day's record or overwrites the existing one with the requested times (source CORRECTION). */
    @Transactional
    public CorrectionView approve(AuthenticatedUser reviewer, long id, String remarks, int version) {
        AttendanceCorrection correction = lockForReview(reviewer, id, version);
        Employee employee = employees.findWithSchedule(correction.getEmployee().getId()).orElseThrow();
        Locked locked = recorder.lockOrCreate(employee.getId(), correction.getWorkDate(),
                correction.getRequestedCheckIn(), AttendanceSource.CORRECTION);
        RecordState after = recorder.write(employee, locked.record(), correction.getRequestedCheckIn(),
                correction.getRequestedCheckOut(), AttendanceSource.CORRECTION);
        correction.approve(reviewer.userId(), remarks, time.now());
        ZoneId zone = time.zone();
        Map<String, Object> afterData = after.auditData(zone);
        afterData.put("correctionId", correction.getId());
        audit.record(AuditCategory.ATTENDANCE, "CORRECTION_APPROVED", "AttendanceRecord", after.id(),
                "Approved attendance correction #" + correction.getId() + " for " + employee.getFullName() + " on "
                        + NoticeText.date(correction.getWorkDate()),
                locked.created() ? null : locked.before().auditData(zone), afterData);
        return reviewed(correction, employee, "approved");
    }

    @Transactional
    public CorrectionView reject(AuthenticatedUser reviewer, long id, String remarks, int version) {
        AttendanceCorrection correction = lockForReview(reviewer, id, version);
        Employee employee = employees.findWithSchedule(correction.getEmployee().getId()).orElseThrow();
        correction.reject(reviewer.userId(), remarks, time.now());
        audit.record(AuditCategory.ATTENDANCE, "CORRECTION_REJECTED", "AttendanceCorrection", correction.getId(),
                "Rejected attendance correction #" + correction.getId() + " for " + employee.getFullName() + " on "
                        + NoticeText.date(correction.getWorkDate()),
                null, Map.of("remarks", remarks));
        return reviewed(correction, employee, "rejected");
    }

    @Transactional
    public CorrectionView cancel(AuthenticatedUser user, long id) {
        AttendanceCorrection correction = corrections.findForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("Correction"));
        if (correction.getEmployee().getId() != user.employeeId()) {
            throw ApiException.forbidden();
        }
        correction.cancel();
        corrections.flush();
        return CorrectionView.of(correction, time.zone());
    }

    /** Checks in this order: exists, not the reviewer's own, still pending, version unchanged. */
    private AttendanceCorrection lockForReview(AuthenticatedUser reviewer, long id, int version) {
        AttendanceCorrection correction = corrections.findForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("Correction"));
        if (correction.getEmployee().getId() == reviewer.employeeId()) {
            throw new ApiException(ErrorCode.SELF_APPROVAL);
        }
        correction.requirePending();
        if (correction.getVersion() != version) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        return correction;
    }

    private CorrectionView reviewed(AttendanceCorrection correction, Employee employee, String outcome) {
        corrections.flush();
        String remarks = correction.getReviewRemarks();
        notifications.notify(employee.getUser().getId(), NotificationType.CORRECTION_REVIEWED,
                "Attendance correction " + outcome,
                "Your correction for " + NoticeText.date(correction.getWorkDate()) + " was " + outcome + "."
                        + (remarks == null ? "" : " Remarks: " + NoticeText.quote(remarks)),
                LINK, "correction:" + correction.getId() + ":REVIEWED");
        return CorrectionView.of(correction, time.zone());
    }
}
