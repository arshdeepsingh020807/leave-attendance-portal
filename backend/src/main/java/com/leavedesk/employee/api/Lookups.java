package com.leavedesk.employee.api;

import java.util.List;

/** Options for form dropdowns. */
public record Lookups(List<DepartmentOption> departments, List<NamedRef> managers, List<NamedRef> leavePolicies,
        List<NamedRef> workSchedules) {

    public record DepartmentOption(long id, String name, String code) {
    }
}
