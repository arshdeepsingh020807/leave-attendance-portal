package com.leavedesk.holiday;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "holiday")
public class Holiday {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "holiday_date")
    private LocalDate date;

    private String name;

    @Enumerated(EnumType.STRING)
    private HolidayType type;

    private String description;
    private Instant createdAt = Instant.now();

    @Version
    private int version;

    protected Holiday() {
    }

    public Holiday(LocalDate date, String name, HolidayType type, String description) {
        this.date = date;
        this.name = name;
        this.type = type;
        this.description = description;
    }

    public Long getId() { return id; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public HolidayType getType() { return type; }
    public void setType(HolidayType type) { this.type = type; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Instant getCreatedAt() { return createdAt; }
    public int getVersion() { return version; }
}
