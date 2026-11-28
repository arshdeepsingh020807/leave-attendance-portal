package com.leavedesk.leave.balance;

import java.math.BigDecimal;
import java.time.Instant;

import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.balance.domain.LedgerEntryType;
import com.leavedesk.leave.type.LeaveType;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the leave balance API. */
public final class BalanceDtos {

    private BalanceDtos() {
    }

    public record TypeSummary(long id, String code, String name, String color, boolean paid,
            boolean requiresBalance) {

        static TypeSummary of(LeaveType type) {
            return new TypeSummary(type.getId(), type.getCode(), type.getName(), type.getColor(), type.isPaid(),
                    type.isRequiresBalance());
        }
    }

    public record BalanceResponse(long balanceId, TypeSummary leaveType, int year, BigDecimal allocated,
            BigDecimal carried, BigDecimal adjusted, BigDecimal used, BigDecimal pending, BigDecimal available) {

        static BalanceResponse of(LeaveType type, Balance balance) {
            return new BalanceResponse(balance.id(), TypeSummary.of(type), balance.year(), balance.allocated(),
                    balance.carried(), balance.adjusted(), balance.used(), balance.pending(),
                    balance.availableOrNull());
        }
    }

    public record Actor(long id, String name) {
    }

    public record LedgerEntry(long id, LedgerEntryType entryType, BigDecimal amount, Long requestId, Actor actor,
            String note, Instant createdAt) {
    }

    public record AdjustmentRequest(
            @NotNull(message = "Choose an employee.") Long employeeId,
            @NotNull(message = "Choose a leave type.") Long leaveTypeId,
            @NotNull(message = "Enter the year.") @Min(value = 2000, message = "Enter a year from 2000 to 2100.")
            @Max(value = 2100, message = "Enter a year from 2000 to 2100.") Integer year,
            @NotNull(message = "Enter the number of days.")
            @DecimalMin(value = "-365", message = "The adjustment must be between -365 and 365 days.")
            @DecimalMax(value = "365", message = "The adjustment must be between -365 and 365 days.")
            @Digits(integer = 3, fraction = 2, message = "Use at most two decimal places.") BigDecimal amount,
            @NotBlank(message = "Enter the reason for the adjustment.")
            @Size(min = 3, max = 300, message = "The reason must be 3 to 300 characters.") String note) {
    }
}
