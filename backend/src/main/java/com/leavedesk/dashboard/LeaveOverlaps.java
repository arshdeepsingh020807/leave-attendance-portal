package com.leavedesk.dashboard;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.leavedesk.dashboard.DashboardViews.Away;
import com.leavedesk.dashboard.DashboardViews.Overlap;

/** Finds the dates on which two or more team members are away at once (REQ-DASH-02). */
public final class LeaveOverlaps {

    private LeaveOverlaps() {
    }

    /**
     * Groups consecutive dates within the window on which at least two different members are away into one alert.
     * Each alert lists every leave that touches those dates, in start-date order.
     */
    public static List<Overlap> find(List<Away> leave, LocalDate from, LocalDate to) {
        List<Overlap> alerts = new ArrayList<>();
        LocalDate start = null;
        int peak = 0;
        for (LocalDate date = from; !date.isAfter(to.plusDays(1)); date = date.plusDays(1)) {
            int away = date.isAfter(to) ? 0 : away(leave, date);
            if (away >= 2) {
                start = start == null ? date : start;
                peak = Math.max(peak, away);
            } else if (start != null) {
                alerts.add(alert(leave, start, date.minusDays(1), peak));
                start = null;
                peak = 0;
            }
        }
        return alerts;
    }

    private static int away(List<Away> leave, LocalDate date) {
        Set<Long> members = new HashSet<>();
        leave.stream().filter(item -> covers(item, date, date)).forEach(item -> members.add(item.employeeId()));
        return members.size();
    }

    private static Overlap alert(List<Away> leave, LocalDate from, LocalDate to, int peak) {
        return new Overlap(from, to, peak, leave.stream().filter(item -> covers(item, from, to))
                .sorted(Comparator.comparing(Away::startDate).thenComparing(Away::name)).toList());
    }

    private static boolean covers(Away item, LocalDate from, LocalDate to) {
        return !item.startDate().isAfter(to) && !item.endDate().isBefore(from);
    }
}
