package com.leavedesk.leave.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.leave.LeaveIntegrationTest;

/** Parallel requests released together by a latch; the database locks must leave exactly one winner. */
class LeaveConcurrencyIT extends LeaveIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);

    private List<Integer> race(List<Callable<ResultActions>> calls) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(calls.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<ResultActions>> futures = new ArrayList<>();
            for (Callable<ResultActions> call : calls) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<ResultActions> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS).andReturn().getResponse().getStatus());
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @Tag("REQ-LV-16")
    @Tag("REQ-LV-06")
    void parallelSubmissionsNeverOverdrawTheBalance() throws Exception {
        long elType = typeId("EL");
        assertThat(elType).isPositive();
        List<Integer> statuses = race(List.of(
                () -> submit(employee, "EL", MONDAY, MONDAY.plusDays(4), "FULL_DAY"),
                () -> submit(employee, "EL", MONDAY.plusDays(7), MONDAY.plusDays(11), "FULL_DAY")));
        assertThat(statuses).containsExactlyInAnyOrder(201, 422);
        assertThat(balance(employee, "EL", 2026, "pending")).isEqualByComparingTo("5");
        assertThat(available(employee, "EL", 2026)).isEqualByComparingTo("2.5");
    }

    @Test
    @Tag("REQ-LV-16")
    @Tag("REQ-LV-05")
    void parallelSubmissionsForTheSameDatesCreateOneRequest() throws Exception {
        List<Integer> statuses = race(List.of(
                () -> submit(employee, "CL", MONDAY, MONDAY, "FULL_DAY"),
                () -> submit(employee, "SL", MONDAY, MONDAY, "FULL_DAY")));
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.sql("SELECT count(*) FROM leave_request").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    @Tag("REQ-WF-06")
    @Tag("REQ-LV-16")
    void theSameApprovalSentTwiceInParallelSucceedsOnce() throws Exception {
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        approve(manager, id);
        String body = "{'version':" + version(id) + "}";
        List<Integer> statuses = race(List.of(() -> act(hr, id, "approve", body), () -> act(hr, id, "approve", body)));
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(ledgerTypes(id)).containsExactly("RESERVE", "RELEASE", "DEDUCT");
        assertThat(notifications(employee, "LEAVE_APPROVED")).isEqualTo(1);
    }

    @Test
    @Tag("REQ-WF-06")
    @Tag("REQ-WF-05")
    void managerAndHrActingAtOnceNeverSkipAStage() throws Exception {
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        String body = "{'version':0}";
        List<Integer> statuses = race(List.of(() -> act(manager, id, "approve", body),
                () -> act(hr, id, "approve", body)));
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(statusOf(id)).isEqualTo("PENDING_HR");
    }

    @Test
    @Tag("REQ-LV-16")
    void approvalAndCancellationRacingLeaveOneOutcome() throws Exception {
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        String body = "{'version':0}";
        List<Integer> statuses = race(List.of(() -> act(manager, id, "reject",
                        "{'remarks':'Busy week','version':0}"), () -> act(employee, id, "cancel", body)));
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(ledgerTypes(id)).containsExactly("RESERVE", "RELEASE");
    }

    @Test
    @Tag("REQ-LV-16")
    @Tag("REQ-LV-08")
    void parallelFirstReadsCreateEachBalanceOnce() throws Exception {
        List<Integer> statuses = race(List.of(
                () -> mvc.perform(get("/api/leave-balances/me").with(as(employee))),
                () -> mvc.perform(get("/api/leave-balances/me").with(as(employee))),
                () -> mvc.perform(get("/api/leave-balances/me").with(as(employee)))));
        assertThat(statuses).containsOnly(200);
        assertThat(jdbc.sql("SELECT count(*) FROM leave_balance WHERE employee_id = ?").param(employee.employeeId())
                .query(Integer.class).single()).isEqualTo(5);
        assertThat(balance(employee, "CL", 2026, "allocated")).isEqualByComparingTo("6");
    }
}
