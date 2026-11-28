package com.leavedesk.holiday;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.holiday.HolidayDtos.HolidayRequest;
import com.leavedesk.holiday.HolidayDtos.HolidayResponse;

/** Holiday maintenance. Every change publishes {@link HolidayChanged} so affected leave is re-priced. */
@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final AuditService audit;
    private final ApplicationEventPublisher events;

    public HolidayService(HolidayRepository holidays, AuditService audit, ApplicationEventPublisher events) {
        this.holidays = holidays;
        this.audit = audit;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<HolidayResponse> list(int year) {
        return holidays.findByDateBetweenOrderByDate(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).stream()
                .map(HolidayResponse::of).toList();
    }

    @Transactional
    public HolidayResponse create(HolidayRequest body) {
        requireFreeDate(body.date());
        Holiday holiday = holidays.saveAndFlush(new Holiday(body.date(), body.name().trim(), body.type(),
                body.description()));
        audit.record(AuditCategory.ORGANIZATION, "HOLIDAY_CREATED", "Holiday", holiday.getId(),
                "Added holiday " + holiday.getName() + " on " + holiday.getDate(), null, snapshot(holiday));
        events.publishEvent(new HolidayChanged(holiday.getDate(),
                "Holiday " + holiday.getName() + " added on " + holiday.getDate()));
        return HolidayResponse.of(holiday);
    }

    @Transactional
    public HolidayResponse update(long id, HolidayRequest body) {
        Holiday holiday = require(id, body.version());
        LocalDate previousDate = holiday.getDate();
        if (!previousDate.equals(body.date())) {
            requireFreeDate(body.date());
        }
        Map<String, Object> before = snapshot(holiday);
        holiday.setDate(body.date());
        holiday.setName(body.name().trim());
        holiday.setType(body.type());
        holiday.setDescription(body.description());
        holidays.saveAndFlush(holiday);
        audit.record(AuditCategory.ORGANIZATION, "HOLIDAY_UPDATED", "Holiday", holiday.getId(),
                "Updated holiday " + holiday.getName(), before, snapshot(holiday));
        if (!previousDate.equals(holiday.getDate())) {
            String moved = "Holiday " + holiday.getName() + " moved from " + previousDate + " to " + holiday.getDate();
            events.publishEvent(new HolidayChanged(previousDate, moved));
            events.publishEvent(new HolidayChanged(holiday.getDate(), moved));
        }
        return HolidayResponse.of(holiday);
    }

    @Transactional
    public void delete(long id, Integer version) {
        Holiday holiday = require(id, version);
        holidays.delete(holiday);
        holidays.flush();
        audit.record(AuditCategory.ORGANIZATION, "HOLIDAY_DELETED", "Holiday", id,
                "Removed holiday " + holiday.getName() + " on " + holiday.getDate(), snapshot(holiday), null);
        events.publishEvent(new HolidayChanged(holiday.getDate(),
                "Holiday " + holiday.getName() + " on " + holiday.getDate() + " removed"));
    }

    private Holiday require(long id, Integer version) {
        Holiday holiday = holidays.findById(id).orElseThrow(() -> ApiException.notFound("Holiday"));
        if (version == null || version != holiday.getVersion()) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        return holiday;
    }

    private void requireFreeDate(LocalDate date) {
        if (holidays.existsByDate(date)) {
            throw new ApiException(ErrorCode.DUPLICATE, "There is already a holiday on " + date + ".");
        }
    }

    private static Map<String, Object> snapshot(Holiday holiday) {
        return Map.of("date", holiday.getDate().toString(), "name", holiday.getName(),
                "type", holiday.getType().name());
    }
}
