package com.leavedesk.schedule;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Set;

import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Working hours and working days applied to the employees assigned to it. */
@Entity
@Table(name = "work_schedule")
public class WorkSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    // Wall-clock times: without this, hibernate.jdbc.time_zone=UTC shifts them by the JVM's offset on every read.
    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime startTime;

    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime endTime;

    private short graceMinutes;
    private short halfDayMinutes;
    private short fullDayMinutes;
    /** Bit mask: Monday = 1, Tuesday = 2, ... Sunday = 64. */
    private short workingDays;
    private boolean isDefault;
    private Instant createdAt = Instant.now();

    @Version
    private int version;

    protected WorkSchedule() {
    }

    public WorkSchedule(String name, LocalTime startTime, LocalTime endTime, int graceMinutes, int halfDayMinutes,
            int fullDayMinutes, Set<DayOfWeek> workingDays) {
        this.name = name;
        update(name, startTime, endTime, graceMinutes, halfDayMinutes, fullDayMinutes, workingDays);
    }

    public final void update(String name, LocalTime startTime, LocalTime endTime, int graceMinutes, int halfDayMinutes,
            int fullDayMinutes, Set<DayOfWeek> workingDays) {
        this.name = name;
        this.startTime = startTime;
        this.endTime = endTime;
        this.graceMinutes = (short) graceMinutes;
        this.halfDayMinutes = (short) halfDayMinutes;
        this.fullDayMinutes = (short) fullDayMinutes;
        this.workingDays = toMask(workingDays);
    }

    public boolean isWorkingDay(DayOfWeek day) {
        return (workingDays & (1 << (day.getValue() - 1))) != 0;
    }

    public Set<DayOfWeek> getWorkingDays() {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            if (isWorkingDay(day)) {
                days.add(day);
            }
        }
        return days;
    }

    static short toMask(Set<DayOfWeek> days) {
        int mask = 0;
        for (DayOfWeek day : days) {
            mask |= 1 << (day.getValue() - 1);
        }
        return (short) mask;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public int getGraceMinutes() { return graceMinutes; }
    public int getHalfDayMinutes() { return halfDayMinutes; }
    public int getFullDayMinutes() { return fullDayMinutes; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean isDefault) { this.isDefault = isDefault; }
    public int getVersion() { return version; }
}
