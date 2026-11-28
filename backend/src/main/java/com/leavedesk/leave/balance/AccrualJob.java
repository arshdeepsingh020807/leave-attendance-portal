package com.leavedesk.leave.balance;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.leave.type.LeaveType;
import com.leavedesk.leave.type.LeaveTypeRepository;

/**
 * Posts due allocations, monthly accruals and carry-forward for every active employee. It runs at start-up (to
 * catch up after downtime) and every few hours, so the first-of-month accrual lands early that day in any
 * organisation time zone; reads bring balances up to date as well, and every entry is idempotent. Each employee is
 * processed in their own transaction so one failure does not hold back the rest.
 */
@Component
public class AccrualJob {

    private static final Logger log = LoggerFactory.getLogger(AccrualJob.class);

    private final EntitlementService entitlements;
    private final LeaveTypeRepository types;
    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;
    private final OrgTime time;

    public AccrualJob(EntitlementService entitlements, LeaveTypeRepository types, JdbcClient jdbc,
            TransactionTemplate transactions, OrgTime time) {
        this.entitlements = entitlements;
        this.types = types;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.time = time;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void catchUpAtStartup() {
        run();
    }

    /** @return the number of employees whose balances could not be brought up to date */
    @Scheduled(cron = "0 15 */6 * * *")
    public int run() {
        int year = time.today().getYear();
        List<LeaveType> active = types.findByActiveTrueOrderBySortOrderAscNameAsc();
        List<Long> employees = jdbc.sql("SELECT id FROM employee WHERE status = 'ACTIVE' ORDER BY id")
                .query(Long.class).list();
        int failures = 0;
        for (long employeeId : employees) {
            try {
                transactions.executeWithoutResult(status -> entitlements.refresh(employeeId, year, active));
            } catch (RuntimeException ex) {
                failures++;
                log.error("Could not update leave balances of employee {}", employeeId, ex);
            }
        }
        return failures;
    }
}
