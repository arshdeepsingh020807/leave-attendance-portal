package com.leavedesk.leave.compoff;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the comp-off API. */
public final class CompOffDtos {

    private CompOffDtos() {
    }

    public record SubmitRequest(
            @NotNull(message = "Enter the date you worked.") LocalDate workDate,
            @NotBlank(message = "Enter a reason.")
            @Size(min = 3, max = 1000, message = "The reason must be 3 to 1000 characters.") String reason) {
    }

    public record ReviewRequest(
            @Size(max = 1000, message = "Remarks can be at most 1000 characters.") String remarks,
            @NotNull(message = "The request version is required.") Integer version) {
    }

    public record EmployeeRef(long id, String name, String employeeCode, String department) {
    }

    public record CompOffResponse(long id, EmployeeRef employee, LocalDate workDate, BigDecimal days, String reason,
            CompOffRequest.Status status, String reviewRemarks, Instant reviewedAt, LocalDate expiresOn,
            boolean expired, Instant createdAt, int version) {

        static CompOffResponse of(CompOffRequest request) {
            var employee = request.getEmployee();
            return new CompOffResponse(request.getId(), new EmployeeRef(employee.getId(), employee.getFullName(),
                    employee.getEmployeeCode(), employee.getDepartment().getName()), request.getWorkDate(),
                    request.getDays(), request.getReason(), request.getStatus(), request.getReviewRemarks(),
                    request.getReviewedAt(), request.getExpiresOn(), request.isExpired(), request.getCreatedAt(),
                    request.getVersion());
        }
    }
}
