package com.leavedesk.leave.type;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the leave type API. */
public final class LeaveTypeDtos {

    private LeaveTypeDtos() {
    }

    public record LeaveTypeResponse(long id, String code, String name, String description, boolean paid,
            boolean requiresBalance, boolean allowHalfDay, int maxBackdateDays, Integer maxConsecutiveDays,
            boolean compOff, String color, boolean active, int sortOrder, int version) {

        static LeaveTypeResponse of(LeaveType type) {
            return new LeaveTypeResponse(type.getId(), type.getCode(), type.getName(), type.getDescription(),
                    type.isPaid(), type.isRequiresBalance(), type.isAllowHalfDay(), type.getMaxBackdateDays(),
                    type.getMaxConsecutiveDays(), type.isCompOff(), type.getColor(), type.isActive(),
                    type.getSortOrder(), type.getVersion());
        }
    }

    /** Create and update body. {@code code} is fixed after creation; {@code version} is required on update. */
    public record LeaveTypeRequest(
            @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,9}$",
                    message = "Use 2 to 10 capital letters, digits or underscores, starting with a letter.")
            String code,
            @NotBlank(message = "Enter a name.") @Size(max = 60, message = "Use at most 60 characters.") String name,
            @Size(max = 300, message = "Use at most 300 characters.") String description,
            boolean paid,
            boolean requiresBalance,
            boolean allowHalfDay,
            @Min(value = 0, message = "Back-dating must be between 0 and 90 days.")
            @Max(value = 90, message = "Back-dating must be between 0 and 90 days.") int maxBackdateDays,
            @Min(value = 1, message = "The maximum length must be at least 1 day.")
            @Max(value = 365, message = "The maximum length must be at most 365 days.") Integer maxConsecutiveDays,
            boolean compOff,
            @NotNull(message = "Choose a colour.")
            @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Use a colour like #2563eb.") String color,
            boolean active,
            @Min(value = 0, message = "The sort order must be between 0 and 999.")
            @Max(value = 999, message = "The sort order must be between 0 and 999.") int sortOrder,
            Integer version) {
    }
}
