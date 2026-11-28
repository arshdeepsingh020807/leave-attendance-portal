package com.leavedesk.employee.service;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.audit.AuditSnapshot;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.employee.api.ProfileUpdateRequest;
import com.leavedesk.employee.api.ProfileView;

/** The signed-in employee's own profile. Only contact details are self-editable (REQ-EMP-03). */
@Service
public class ProfileService {

    private final EmployeeRepository employees;
    private final AuditService audit;
    private final OrgTime time;

    public ProfileService(EmployeeRepository employees, AuditService audit, OrgTime time) {
        this.employees = employees;
        this.audit = audit;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public ProfileView get(long employeeId) {
        return toView(load(employeeId));
    }

    @Transactional
    public ProfileView update(long employeeId, ProfileUpdateRequest request) {
        Employee employee = load(employeeId);
        if (employee.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        if (request.dateOfBirth() != null && !request.dateOfBirth().isBefore(time.today())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage(),
                    Map.of("errors", Map.of("dateOfBirth", "Enter a date of birth in the past.")));
        }
        Map<String, Object> before = snapshot(employee);
        employee.setPhone(clean(request.phone()));
        employee.setDateOfBirth(request.dateOfBirth());
        employee.setAddress(clean(request.address()));
        employee.setEmergencyContactName(clean(request.emergencyContactName()));
        employee.setEmergencyContactPhone(clean(request.emergencyContactPhone()));
        employees.saveAndFlush(employee);
        audit.record(AuditCategory.EMPLOYEE, "PROFILE_UPDATED", "EMPLOYEE", employeeId, "Updated their own profile",
                before, snapshot(employee));
        return toView(employee);
    }

    private Employee load(long employeeId) {
        return employees.findWithDetailsById(employeeId).orElseThrow(() -> ApiException.notFound("Employee"));
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static Map<String, Object> snapshot(Employee employee) {
        return AuditSnapshot.of("phone", employee.getPhone(), "dateOfBirth", employee.getDateOfBirth(),
                "address", employee.getAddress(), "emergencyContactName", employee.getEmergencyContactName(),
                "emergencyContactPhone", employee.getEmergencyContactPhone());
    }

    private static ProfileView toView(Employee employee) {
        return new ProfileView(employee.getId(), employee.getEmployeeCode(), employee.getFirstName(),
                employee.getLastName(), employee.getUser().getEmail(), employee.getDesignation(),
                employee.getDepartment().getName(),
                employee.getManager() == null ? null : employee.getManager().getFullName(),
                employee.getJoiningDate(), employee.getEmploymentType(), employee.getPhone(),
                employee.getDateOfBirth(), employee.getAddress(), employee.getEmergencyContactName(),
                employee.getEmergencyContactPhone(), employee.getVersion());
    }
}
