package com.leavedesk.leave.policy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.leave.balance.domain.Accrual;
import com.leavedesk.leave.policy.LeavePolicyDtos.PolicyRequest;
import com.leavedesk.leave.policy.LeavePolicyDtos.PolicyResponse;
import com.leavedesk.leave.policy.LeavePolicyDtos.RuleRequest;
import com.leavedesk.leave.policy.LeavePolicyDtos.RuleResponse;
import com.leavedesk.leave.type.LeaveTypeRepository;

/**
 * Leave policies and their rules. Rules are effective-dated and append-only: saving rules adds a new version that
 * applies to allocations and accruals posted from its effective date on; balances already posted never change.
 */
@Service
public class LeavePolicyService {

    private final LeavePolicyRepository policies;
    private final LeavePolicyRuleRepository rules;
    private final LeaveTypeRepository types;
    private final JdbcClient jdbc;
    private final OrgTime time;
    private final AuditService audit;

    public LeavePolicyService(LeavePolicyRepository policies, LeavePolicyRuleRepository rules,
            LeaveTypeRepository types, JdbcClient jdbc, OrgTime time, AuditService audit) {
        this.policies = policies;
        this.rules = rules;
        this.types = types;
        this.jdbc = jdbc;
        this.time = time;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<PolicyResponse> list() {
        List<LeavePolicy> all = policies.findAllByOrderByNameAsc();
        Map<Long, List<LeavePolicyRule>> rulesByPolicy = rules
                .findWithTypeByPolicyIdIn(all.stream().map(LeavePolicy::getId).toList()).stream()
                .collect(Collectors.groupingBy(LeavePolicyRule::getPolicyId));
        Map<Long, Long> employeeCounts = new HashMap<>();
        jdbc.sql("SELECT leave_policy_id, count(*) FROM employee WHERE status = 'ACTIVE' GROUP BY leave_policy_id")
                .query(rs -> {
                    employeeCounts.put(rs.getLong(1), rs.getLong(2));
                });
        return all.stream().map(policy -> response(policy, rulesByPolicy.getOrDefault(policy.getId(), List.of()),
                employeeCounts.getOrDefault(policy.getId(), 0L))).toList();
    }

    @Transactional
    public PolicyResponse create(PolicyRequest body) {
        if (policies.existsByNameIgnoreCase(body.name().trim())) {
            throw new ApiException(ErrorCode.DUPLICATE, "A leave policy with this name already exists.");
        }
        if (body.isDefault() && !body.active()) {
            throw ApiException.rule("The default policy must be active.");
        }
        LeavePolicy policy = new LeavePolicy(body.name().trim());
        policy.setDescription(body.description());
        policy.setActive(body.active());
        makeDefaultIf(body.isDefault(), policy);
        policies.saveAndFlush(policy);
        if (body.rules() != null && !body.rules().isEmpty()) {
            addRules(policy, body.rules());
        }
        audit.record(AuditCategory.POLICY, "LEAVE_POLICY_CREATED", "LeavePolicy", policy.getId(),
                "Created leave policy " + policy.getName(), null, snapshot(policy));
        return single(policy);
    }

    @Transactional
    public PolicyResponse update(long id, PolicyRequest body) {
        LeavePolicy policy = require(id);
        if (body.version() == null || body.version() != policy.getVersion()) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        if (!policy.getName().equalsIgnoreCase(body.name().trim())
                && policies.existsByNameIgnoreCase(body.name().trim())) {
            throw new ApiException(ErrorCode.DUPLICATE, "A leave policy with this name already exists.");
        }
        if (policy.isDefaultPolicy() && !body.isDefault()) {
            throw ApiException.rule("Make another policy the default instead.");
        }
        if (body.isDefault() && !body.active()) {
            throw ApiException.rule("The default policy must be active.");
        }
        Map<String, Object> before = snapshot(policy);
        makeDefaultIf(body.isDefault() && !policy.isDefaultPolicy(), policy);
        policy.setName(body.name().trim());
        policy.setDescription(body.description());
        policy.setActive(body.active());
        policies.saveAndFlush(policy);
        audit.record(AuditCategory.POLICY, "LEAVE_POLICY_UPDATED", "LeavePolicy", policy.getId(),
                "Updated leave policy " + policy.getName(), before, snapshot(policy));
        return single(policy);
    }

    @Transactional
    public PolicyResponse saveRules(long id, List<RuleRequest> requested) {
        LeavePolicy policy = require(id);
        List<LeavePolicyRule> added = addRules(policy, requested);
        audit.record(AuditCategory.POLICY, "LEAVE_POLICY_RULES_ADDED", "LeavePolicy", policy.getId(),
                "Added " + added.size() + " rule version(s) to " + policy.getName(), null,
                Map.of("rules", added.stream().map(rule -> Map.of("leaveType", rule.getLeaveType().getCode(),
                        "annualQuota", rule.getAnnualQuota(), "accrual", rule.getAccrual().name(),
                        "carryForwardCap", rule.getCarryForwardCap(),
                        "effectiveFrom", rule.getEffectiveFrom().toString())).toList()));
        return single(policy);
    }

    private List<LeavePolicyRule> addRules(LeavePolicy policy, List<RuleRequest> requested) {
        Set<Long> seen = new HashSet<>();
        // Versions come ordered by effective date, so the last one seen per type is the latest.
        Map<Long, LocalDate> latest = new HashMap<>();
        rules.findWithTypeByPolicyIdIn(List.of(policy.getId()))
                .forEach(rule -> latest.put(rule.getLeaveType().getId(), rule.getEffectiveFrom()));
        List<LeavePolicyRule> added = new ArrayList<>();
        for (RuleRequest rule : requested) {
            if (!seen.add(rule.leaveTypeId())) {
                throw ApiException.rule("Each leave type can appear only once in a rule change.");
            }
            var type = types.findById(rule.leaveTypeId()).orElseThrow(() -> ApiException.notFound("Leave type"));
            if (rule.accrual() == Accrual.NONE && rule.annualQuota().signum() != 0) {
                throw ApiException.rule("Use a quota of 0 for " + type.getName() + " when nothing accrues.");
            }
            LocalDate current = latest.get(type.getId());
            if (current != null && !rule.effectiveFrom().isAfter(current)) {
                throw ApiException.rule("The new rule for " + type.getName() + " must take effect after "
                        + current + ", when the current rule started.");
            }
            added.add(new LeavePolicyRule(policy.getId(), type, scaled(rule.annualQuota()), rule.accrual(),
                    scaled(rule.carryForwardCap()), rule.effectiveFrom()));
        }
        return rules.saveAllAndFlush(added);
    }

    /** Clears the previous default first, before the policy itself changes, so it is saved exactly once. */
    private void makeDefaultIf(boolean makeDefault, LeavePolicy policy) {
        if (!makeDefault) {
            return;
        }
        Optional<LeavePolicy> previous = policies.findByDefaultPolicyTrue();
        previous.ifPresent(other -> {
            other.setDefaultPolicy(false);
            policies.saveAndFlush(other);
        });
        policy.setDefaultPolicy(true);
    }

    private LeavePolicy require(long id) {
        return policies.findById(id).orElseThrow(() -> ApiException.notFound("Leave policy"));
    }

    private PolicyResponse single(LeavePolicy policy) {
        long count = jdbc.sql("SELECT count(*) FROM employee WHERE status = 'ACTIVE' AND leave_policy_id = ?")
                .param(policy.getId()).query(Long.class).single();
        return response(policy, rules.findWithTypeByPolicyIdIn(List.of(policy.getId())), count);
    }

    /**
     * Shows the version in force today for each leave type and any versions scheduled after it. {@code versions}
     * are ordered by effective date.
     */
    private PolicyResponse response(LeavePolicy policy, Collection<LeavePolicyRule> versions, long employeeCount) {
        LocalDate today = time.today();
        Map<Long, LocalDate> inForce = new HashMap<>();
        for (LeavePolicyRule rule : versions) {
            if (!rule.getEffectiveFrom().isAfter(today)) {
                inForce.put(rule.getLeaveType().getId(), rule.getEffectiveFrom());
            }
        }
        List<RuleResponse> shown = versions.stream()
                .filter(rule -> !rule.getEffectiveFrom().isBefore(
                        inForce.getOrDefault(rule.getLeaveType().getId(), LocalDate.MIN)))
                .map(RuleResponse::of).toList();
        return new PolicyResponse(policy.getId(), policy.getName(), policy.getDescription(),
                policy.isDefaultPolicy(), policy.isActive(), employeeCount, shown, policy.getVersion());
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static Map<String, Object> snapshot(LeavePolicy policy) {
        return Map.of("name", policy.getName(), "isDefault", policy.isDefaultPolicy(), "active", policy.isActive());
    }
}
