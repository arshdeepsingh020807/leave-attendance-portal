package com.leavedesk.leave.policy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.leavedesk.leave.balance.domain.Accrual;
import com.leavedesk.leave.balance.domain.PolicyRule;
import com.leavedesk.leave.type.LeaveType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** An effective-dated, append-only rule version: new versions are added, existing ones never change. */
@Entity
@Table(name = "leave_policy_rule")
public class LeavePolicyRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "policy_id")
    private Long policyId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "leave_type_id")
    private LeaveType leaveType;

    private BigDecimal annualQuota;

    @Enumerated(EnumType.STRING)
    private Accrual accrual;

    private BigDecimal carryForwardCap;
    private LocalDate effectiveFrom;
    private Instant createdAt = Instant.now();

    protected LeavePolicyRule() {
    }

    public LeavePolicyRule(long policyId, LeaveType leaveType, BigDecimal annualQuota, Accrual accrual,
            BigDecimal carryForwardCap, LocalDate effectiveFrom) {
        this.policyId = policyId;
        this.leaveType = leaveType;
        this.annualQuota = annualQuota;
        this.accrual = accrual;
        this.carryForwardCap = carryForwardCap;
        this.effectiveFrom = effectiveFrom;
    }

    public PolicyRule toRule() {
        return new PolicyRule(annualQuota, accrual, carryForwardCap, effectiveFrom);
    }

    public Long getId() { return id; }
    public Long getPolicyId() { return policyId; }
    public LeaveType getLeaveType() { return leaveType; }
    public BigDecimal getAnnualQuota() { return annualQuota; }
    public Accrual getAccrual() { return accrual; }
    public BigDecimal getCarryForwardCap() { return carryForwardCap; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
}
