package com.leavedesk.leave.policy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.leavedesk.leave.balance.domain.Accrual;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the leave policy API. */
public final class LeavePolicyDtos {

    private LeavePolicyDtos() {
    }

    public record RuleResponse(long id, long leaveTypeId, String leaveTypeName, BigDecimal annualQuota,
            Accrual accrual, BigDecimal carryForwardCap, LocalDate effectiveFrom) {

        static RuleResponse of(LeavePolicyRule rule) {
            return new RuleResponse(rule.getId(), rule.getLeaveType().getId(), rule.getLeaveType().getName(),
                    rule.getAnnualQuota(), rule.getAccrual(), rule.getCarryForwardCap(), rule.getEffectiveFrom());
        }
    }

    public record PolicyResponse(long id, String name, String description, boolean isDefault, boolean active,
            long employeeCount, List<RuleResponse> rules, int version) {
    }

    public record PolicyRequest(
            @NotBlank(message = "Enter a name.") @Size(max = 80, message = "Use at most 80 characters.") String name,
            @Size(max = 300, message = "Use at most 300 characters.") String description,
            boolean isDefault,
            boolean active,
            @Valid List<RuleRequest> rules,
            Integer version) {
    }

    public record RuleRequest(
            @NotNull(message = "Choose a leave type.") Long leaveTypeId,
            @NotNull(message = "Enter the annual quota.")
            @DecimalMin(value = "0", message = "The quota must be between 0 and 365 days.")
            @DecimalMax(value = "365", message = "The quota must be between 0 and 365 days.")
            @Digits(integer = 3, fraction = 2, message = "Use at most two decimal places.") BigDecimal annualQuota,
            @NotNull(message = "Choose how the quota accrues.") Accrual accrual,
            @NotNull(message = "Enter the carry-forward cap.")
            @DecimalMin(value = "0", message = "The cap must be between 0 and 365 days.")
            @DecimalMax(value = "365", message = "The cap must be between 0 and 365 days.")
            @Digits(integer = 3, fraction = 2, message = "Use at most two decimal places.") BigDecimal carryForwardCap,
            @NotNull(message = "Enter the date the rule takes effect.") LocalDate effectiveFrom) {
    }

    public record RulesRequest(@NotEmpty(message = "Add at least one rule.") @Valid List<RuleRequest> rules) {
    }
}
