package com.leavedesk.schedule;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.audit.AuditSnapshot;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

/** Work schedule management (REQ-EMP-07). Exactly one schedule is the default for new employees. */
@Service
public class ScheduleService {

    private final WorkScheduleRepository schedules;
    private final AuditService audit;

    public ScheduleService(WorkScheduleRepository schedules, AuditService audit) {
        this.schedules = schedules;
        this.audit = audit;
    }

    public record ScheduleView(long id, String name, LocalTime startTime, LocalTime endTime, int graceMinutes,
            int halfDayMinutes, int fullDayMinutes, List<DayOfWeek> workingDays, boolean isDefault, int version) {
    }

    @Transactional(readOnly = true)
    public List<ScheduleView> list() {
        return schedules.findAll().stream().sorted(Comparator.comparing(WorkSchedule::getName))
                .map(ScheduleService::toView).toList();
    }

    @Transactional
    public ScheduleView create(ScheduleRequest request) {
        validate(request);
        WorkSchedule schedule = new WorkSchedule(request.name().trim(), request.startTime(), request.endTime(),
                request.graceMinutes(), request.halfDayMinutes(), request.fullDayMinutes(), request.workingDays());
        if (request.wantsDefault()) {
            makeDefault(schedule);
        }
        schedules.saveAndFlush(schedule);
        audit.record(AuditCategory.SETTINGS, "SCHEDULE_CREATED", "WORK_SCHEDULE", schedule.getId(),
                "Created work schedule " + schedule.getName(), null, snapshot(schedule));
        return toView(schedule);
    }

    @Transactional
    public ScheduleView update(long scheduleId, ScheduleRequest request) {
        WorkSchedule schedule = schedules.findById(scheduleId)
                .orElseThrow(() -> ApiException.notFound("Work schedule"));
        if (request.version() == null || schedule.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        validate(request);
        if (schedule.isDefault() && !request.wantsDefault()) {
            throw ApiException.rule("One schedule must always be the default. Make another schedule the default "
                    + "instead.");
        }
        Map<String, Object> before = snapshot(schedule);
        schedule.update(request.name().trim(), request.startTime(), request.endTime(), request.graceMinutes(),
                request.halfDayMinutes(), request.fullDayMinutes(), request.workingDays());
        if (request.wantsDefault() && !schedule.isDefault()) {
            makeDefault(schedule);
        }
        schedules.saveAndFlush(schedule);
        audit.record(AuditCategory.SETTINGS, "SCHEDULE_UPDATED", "WORK_SCHEDULE", scheduleId,
                "Updated work schedule " + schedule.getName(), before, snapshot(schedule));
        return toView(schedule);
    }

    /** The old default is cleared and flushed first, because the database allows only one default at a time. */
    private void makeDefault(WorkSchedule schedule) {
        schedules.findByIsDefaultTrue().ifPresent(current -> {
            current.setDefault(false);
            schedules.saveAndFlush(current);
        });
        schedule.setDefault(true);
    }

    private static void validate(ScheduleRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (!request.endTime().isAfter(request.startTime())) {
            errors.put("endTime", "The end time must be after the start time.");
        }
        if (request.fullDayMinutes() <= request.halfDayMinutes()) {
            errors.put("fullDayMinutes", "The full-day minimum must be longer than the half-day minimum.");
        }
        if (!errors.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage(),
                    Map.of("errors", errors));
        }
    }

    private static Map<String, Object> snapshot(WorkSchedule schedule) {
        return AuditSnapshot.of("name", schedule.getName(), "startTime", schedule.getStartTime().toString(),
                "endTime", schedule.getEndTime().toString(), "graceMinutes", schedule.getGraceMinutes(),
                "halfDayMinutes", schedule.getHalfDayMinutes(), "fullDayMinutes", schedule.getFullDayMinutes(),
                "workingDays", schedule.getWorkingDays(), "isDefault", schedule.isDefault());
    }

    private static ScheduleView toView(WorkSchedule schedule) {
        return new ScheduleView(schedule.getId(), schedule.getName(), schedule.getStartTime(), schedule.getEndTime(),
                schedule.getGraceMinutes(), schedule.getHalfDayMinutes(), schedule.getFullDayMinutes(),
                List.copyOf(schedule.getWorkingDays()), schedule.isDefault(), schedule.getVersion());
    }
}
