package com.leavedesk.report;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

import com.leavedesk.common.error.ApiException;

/** The available reports: URL keys, accepted filters and whether employees may run them on their own data. */
public enum ReportType {
    MONTHLY_ATTENDANCE("monthly-attendance", "Monthly attendance report", true,
            Filter.PERIOD, Filter.EMPLOYEE, Filter.DEPARTMENT),
    EMPLOYEE_ATTENDANCE("employee-attendance", "Employee attendance report", true, Filter.PERIOD, Filter.EMPLOYEE),
    DEPARTMENT_SUMMARY("department-summary", "Department attendance summary", false,
            Filter.PERIOD, Filter.DEPARTMENT),
    LEAVE_UTILISATION("leave-utilisation", "Leave utilisation report", true,
            Filter.PERIOD, Filter.EMPLOYEE, Filter.DEPARTMENT, Filter.LEAVE_TYPE),
    LEAVE_BALANCES("leave-balances", "Leave balance report", true,
            Filter.YEAR, Filter.EMPLOYEE, Filter.DEPARTMENT, Filter.LEAVE_TYPE),
    ABSENTEEISM("absenteeism", "Absenteeism report", false, Filter.PERIOD, Filter.EMPLOYEE, Filter.DEPARTMENT),
    LATE_ARRIVALS("late-arrivals", "Late arrivals report", false, Filter.PERIOD, Filter.EMPLOYEE, Filter.DEPARTMENT),
    WORKING_HOURS("working-hours", "Working hours summary", true, Filter.PERIOD, Filter.EMPLOYEE, Filter.DEPARTMENT),
    APPROVAL_HISTORY("approval-history", "Leave approval history", false,
            Filter.PERIOD, Filter.EMPLOYEE, Filter.DEPARTMENT, Filter.LEAVE_TYPE, Filter.STATUS);

    /** Request parameters a report may accept; any other filter sent for it is rejected. */
    public enum Filter {
        PERIOD, YEAR, EMPLOYEE, DEPARTMENT, LEAVE_TYPE, STATUS
    }

    private final String key;
    private final String title;
    private final boolean selfService;
    private final Set<Filter> filters;

    ReportType(String key, String title, boolean selfService, Filter first, Filter... rest) {
        this.key = key;
        this.title = title;
        this.selfService = selfService;
        this.filters = EnumSet.of(first, rest);
    }

    public static ReportType fromKey(String key) {
        return Arrays.stream(values()).filter(type -> type.key.equals(key)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Report"));
    }

    public String key() {
        return key;
    }

    public String title() {
        return title;
    }

    /** Employees without team or organisation report access may run this report on their own data. */
    public boolean selfService() {
        return selfService;
    }

    public boolean accepts(Filter filter) {
        return filters.contains(filter);
    }

    public Set<Filter> filters() {
        return EnumSet.copyOf(filters);
    }
}
