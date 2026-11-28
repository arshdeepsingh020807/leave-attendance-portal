package com.leavedesk.attendance.record.repo;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.query.NativeQuery;
import org.springframework.stereotype.Repository;

import com.leavedesk.attendance.record.domain.ApprovedLeave;
import com.leavedesk.attendance.record.domain.LeaveSession;

import jakarta.persistence.EntityManager;

/**
 * Reads approved leave straight from the leave tables, so attendance does not depend on the leave module's code.
 * Runs through the JPA session so query-count checks see it.
 */
@Repository
public class ApprovedLeaveReader {

    private static final String SQL = """
            SELECT r.employee_id, r.start_date, r.end_date, r.session, t.name
            FROM leave_request r JOIN leave_type t ON t.id = r.leave_type_id
            WHERE r.status = 'APPROVED' AND r.employee_id IN (:employeeIds)
              AND r.start_date <= :to AND r.end_date >= :from""";

    private final EntityManager entityManager;

    public ApprovedLeaveReader(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Approved leave per employee and date, limited to the inclusive range; one query. */
    public Map<Long, Map<LocalDate, ApprovedLeave>> between(Collection<Long> employeeIds, LocalDate from,
            LocalDate to) {
        Map<Long, Map<LocalDate, ApprovedLeave>> result = new HashMap<>();
        if (employeeIds.isEmpty()) {
            return result;
        }
        for (Object[] row : rows(employeeIds, from, to)) {
            ApprovedLeave leave = new ApprovedLeave((String) row[4], LeaveSession.valueOf((String) row[3]));
            Map<LocalDate, ApprovedLeave> days = result.computeIfAbsent((Long) row[0], id -> new HashMap<>());
            LocalDate last = min((LocalDate) row[2], to);
            for (LocalDate date = max((LocalDate) row[1], from); !date.isAfter(last); date = date.plusDays(1)) {
                days.merge(date, leave, ApprovedLeave::combine);
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked") // Native queries are untyped; the scalars below fix each column's Java type.
    private List<Object[]> rows(Collection<Long> employeeIds, LocalDate from, LocalDate to) {
        return entityManager.createNativeQuery(SQL)
                .setParameter("employeeIds", employeeIds)
                .setParameter("from", from)
                .setParameter("to", to)
                .unwrap(NativeQuery.class)
                .addScalar("employee_id", Long.class)
                .addScalar("start_date", LocalDate.class)
                .addScalar("end_date", LocalDate.class)
                .addScalar("session", String.class)
                .addScalar("name", String.class)
                .getResultList();
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
