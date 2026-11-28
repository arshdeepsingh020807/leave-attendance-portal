package com.leavedesk.leave.type;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A kind of leave (casual, sick, unpaid, ...) and the rules every request of that kind must follow. */
@Entity
@Table(name = "leave_type")
public class LeaveType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String code;
    private String name;
    private String description;
    private boolean paid;
    private boolean requiresBalance;
    private boolean allowHalfDay;
    private int maxBackdateDays;
    private Integer maxConsecutiveDays;
    private boolean compOff;
    private String color;
    private boolean active = true;
    private int sortOrder;
    private Instant createdAt = Instant.now();

    @Version
    private int version;

    protected LeaveType() {
    }

    public LeaveType(String code, String name, boolean compOff) {
        this.code = code;
        this.name = name;
        this.compOff = compOff;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public boolean isPaid() { return paid; }
    public void setPaid(boolean paid) { this.paid = paid; }
    public boolean isRequiresBalance() { return requiresBalance; }
    public void setRequiresBalance(boolean requiresBalance) { this.requiresBalance = requiresBalance; }
    public boolean isAllowHalfDay() { return allowHalfDay; }
    public void setAllowHalfDay(boolean allowHalfDay) { this.allowHalfDay = allowHalfDay; }
    public int getMaxBackdateDays() { return maxBackdateDays; }
    public void setMaxBackdateDays(int maxBackdateDays) { this.maxBackdateDays = maxBackdateDays; }
    public Integer getMaxConsecutiveDays() { return maxConsecutiveDays; }
    public void setMaxConsecutiveDays(Integer maxConsecutiveDays) { this.maxConsecutiveDays = maxConsecutiveDays; }
    public boolean isCompOff() { return compOff; }
    public void setCompOff(boolean compOff) { this.compOff = compOff; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
    public int getVersion() { return version; }
}
