package com.leavedesk.leave.policy;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LeavePolicyRepository extends JpaRepository<LeavePolicy, Long> {

    List<LeavePolicy> findAllByOrderByNameAsc();

    Optional<LeavePolicy> findByDefaultPolicyTrue();

    boolean existsByNameIgnoreCase(String name);
}
