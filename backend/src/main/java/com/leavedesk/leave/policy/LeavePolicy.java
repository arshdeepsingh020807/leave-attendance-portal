package com.leavedesk.leave.policy;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A named set of entitlement rules assigned to employees. */
@Entity
@Table(name = "leave_policy")
public class LeavePolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private String description;

    @Column(name = "is_default")
    private boolean defaultPolicy;

    private boolean active = true;
    private Instant createdAt = Instant.now();

    @Version
    private int version;

    protected LeavePolicy() {
    }

    public LeavePolicy(String name) {
        this.name = name;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public boolean isDefaultPolicy() { return defaultPolicy; }
    public void setDefaultPolicy(boolean defaultPolicy) { this.defaultPolicy = defaultPolicy; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public int getVersion() { return version; }
}
