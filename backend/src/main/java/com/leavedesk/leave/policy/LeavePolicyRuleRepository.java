package com.leavedesk.leave.policy;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LeavePolicyRuleRepository extends JpaRepository<LeavePolicyRule, Long> {

    @Query("""
            select r from LeavePolicyRule r join fetch r.leaveType t
            where r.policyId in :policyIds order by t.sortOrder, t.name, r.effectiveFrom""")
    List<LeavePolicyRule> findWithTypeByPolicyIdIn(Collection<Long> policyIds);
}
