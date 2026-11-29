package com.leavedesk.demo;

import static com.leavedesk.demo.DemoContext.as;
import static com.leavedesk.demo.DemoContext.run;
import static com.leavedesk.leave.request.domain.LeaveSession.FIRST_HALF;
import static com.leavedesk.leave.request.domain.LeaveSession.FULL_DAY;
import static com.leavedesk.leave.request.domain.LeaveSession.SECOND_HALF;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.leave.balance.BalanceDtos.AdjustmentRequest;
import com.leavedesk.leave.balance.BalanceService;
import com.leavedesk.leave.balance.EntitlementService;
import com.leavedesk.leave.balance.LedgerPoster;
import com.leavedesk.leave.balance.domain.LedgerEntryType;
import com.leavedesk.leave.request.ApprovalLog;
import com.leavedesk.leave.request.LeaveRequestDtos.SubmitRequest;
import com.leavedesk.leave.request.LeaveRequestRepository;
import com.leavedesk.leave.request.domain.ActingRole;
import com.leavedesk.leave.request.domain.LeaveAction;
import com.leavedesk.leave.request.domain.LeaveDuration;
import com.leavedesk.leave.request.domain.LeaveRequest;
import com.leavedesk.leave.request.domain.LeaveSession;
import com.leavedesk.leave.request.domain.LeaveStatus;
import com.leavedesk.leave.type.LeaveType;
import com.leavedesk.leave.workflow.LeaveWorkflow;

/**
 * Leave history and live requests. Everything from today on goes through {@link LeaveWorkflow} exactly as the API
 * does. Leave that started in the past cannot be submitted any more (the back-dating rules see the real date), so
 * for it only the submission is replayed here (request row, reservation, history and audit entry, as the workflow
 * writes them); both approvals then go through the real workflow, and finally the timestamps of the request, its
 * history, audit entries and notifications are moved to plausible past times. Ledger entries keep their posting
 * time.
 */
@Component
class DemoLeave {

    private record History(String who, String type, int workingDaysAgo, int days, LeaveSession session,
            String reason) {
    }

    private record Timeline(long requestId, Instant submitted, Instant managerApproved, Instant hrApproved) {
    }

    private static final List<History> HISTORY = List.of(
            new History("divya.menon", "EL", 60, 5, FULL_DAY, "Family vacation in Goa"),
            new History("meghna.sen", "EL", 52, 3, FULL_DAY, "Short holiday in Puducherry"),
            new History(DemoRoster.FORMER, "CL", 50, 1, FULL_DAY, "Personal errand"),
            new History(DemoRoster.EMPLOYEE, "CL", 45, 2, FULL_DAY, "Family function in Mysuru"),
            new History("ritu.bansal", "SL", 44, 1, FULL_DAY, "Migraine"),
            new History("fatima.sheikh", "EL", 40, 2, FULL_DAY, "Sister's wedding in Hyderabad"),
            new History("neeraj.agarwal", "EL", 35, 3, FULL_DAY, "Visiting my parents in Jaipur"),
            new History("arjun.pillai", "EL", 32, 2, FULL_DAY, "Long weekend trip to Hampi"),
            new History("ishaan.gupta", "CL", 30, 1, FIRST_HALF, "Bank appointment in the morning"),
            new History(DemoRoster.HR2, "CL", 28, 1, FULL_DAY, "Parent-teacher meeting at school"),
            new History("deepa.hegde", "SL", 25, 2, FULL_DAY, "Dental surgery and recovery"),
            new History("kunal.jain", "UL", 22, 1, FULL_DAY, "Personal work after using my casual leave"),
            new History(DemoRoster.EMPLOYEE, "SL", 20, 1, FULL_DAY, "Viral fever; resting on the doctor's advice"),
            new History("varun.shetty", "CL", 18, 2, FULL_DAY, "Festival at my home town"),
            new History("tanvi.deshpande", "CL", 15, 1, FULL_DAY, "Moving to a new flat"),
            new History("manish.tiwari", "SL", 12, 1, SECOND_HALF, "Doctor's appointment in the afternoon"),
            new History("amit.choudhary", "EL", 10, 4, FULL_DAY, "Trip to Kerala with my family"),
            new History("rakesh.yadav", "SL", 6, 1, FULL_DAY, "Food poisoning"),
            new History("shreya.kulkarni", "CL", 3, 1, FULL_DAY, "Renewing my passport at the Passport Seva Kendra"));

    private final LeaveWorkflow workflow;
    private final LeaveRequestRepository requests;
    private final EmployeeRepository employees;
    private final EntitlementService entitlements;
    private final LedgerPoster poster;
    private final ApprovalLog approvals;
    private final AuditService audit;
    private final WorkingCalendar calendar;
    private final BalanceService balances;
    private final JdbcClient jdbc;

    DemoLeave(LeaveWorkflow workflow, LeaveRequestRepository requests, EmployeeRepository employees,
            EntitlementService entitlements, LedgerPoster poster, ApprovalLog approvals, AuditService audit,
            WorkingCalendar calendar, BalanceService balances, JdbcClient jdbc) {
        this.workflow = workflow;
        this.requests = requests;
        this.employees = employees;
        this.entitlements = entitlements;
        this.poster = poster;
        this.approvals = approvals;
        this.audit = audit;
        this.calendar = calendar;
        this.balances = balances;
        this.jdbc = jdbc;
    }

    /**
     * Brings last year's balances up to date first, as the accrual job would have in an organisation that already
     * existed, then replays the history in date order (the list is oldest first), so last year's balances are final
     * before this year's carry-forward is worked out.
     */
    void seedHistory(DemoContext demo) {
        settleBalances(demo, demo.today.getYear() - 1);
        List<Timeline> timelines = new ArrayList<>();
        for (History history : HISTORY) {
            LocalDate[] dates = history.session() == FULL_DAY
                    ? demo.span(demo.back(history.workingDaysAgo()), history.days())
                    : new LocalDate[] {demo.back(history.workingDaysAgo()), demo.back(history.workingDaysAgo())};
            long id = replaySubmission(demo, history, dates[0], dates[1]);
            approveBoth(demo, history.who(), id);
            timelines.add(timeline(demo, id, history.type(), dates[0], dates[1]));
        }
        timelines.forEach(this::backdate);
    }

    /** Requests decided today or still open, all through the workflow. */
    void seedCurrent(DemoContext demo) {
        long backdatedSick = submit(demo, "rahul.nair", "SL", demo.back(2), 1, FULL_DAY,
                "Migraine; applying after returning to work");
        approveBoth(demo, "rahul.nair", backdatedSick);

        approveBoth(demo, DemoRoster.EMPLOYEE, submit(demo, DemoRoster.EMPLOYEE, "EL", demo.ahead(10), 3, FULL_DAY,
                "Trip to Coorg with my family"));
        long withdrawn = submit(demo, "pooja.bhat", "EL", demo.ahead(15), 2, FULL_DAY, "Visiting friends in Pune");
        approveBoth(demo, "pooja.bhat", withdrawn);
        run(demo.person("pooja.bhat"), () -> workflow.cancel(demo.person("pooja.bhat"), withdrawn,
                version(withdrawn), "Plans changed; I will apply again later."));
        approveBoth(demo, DemoRoster.FORMER, submit(demo, DemoRoster.FORMER, "CL", demo.ahead(5), 1, FULL_DAY,
                "Personal errand"));

        long rejected = submit(demo, "harsh.vardhan", "CL", demo.ahead(4), 1, FULL_DAY, "Family function");
        run(demo.person("vikram.singh"), () -> workflow.reject(demo.person("vikram.singh"), rejected,
                version(rejected), "Client reviews are scheduled for that day. Please choose another date."));

        // Waiting for manager@: Divya and Sneha overlap, which the approval queue flags.
        submit(demo, "divya.menon", "EL", demo.ahead(6), 2, FULL_DAY, "Cousin's wedding in Kochi");
        submit(demo, "sneha.joshi", "CL", demo.ahead(7), 1, FULL_DAY, "Housewarming at home");
        submit(demo, "aditya.kumar", "EL", demo.ahead(20), 2, FULL_DAY, "Trekking trip to Kudremukh");

        // Approved by the manager and waiting for HR.
        managerApproves(demo, "siddharth.malhotra", submit(demo, "siddharth.malhotra", "EL", demo.ahead(8), 3,
                FULL_DAY, "Attending a friend's wedding in Udaipur"), "Approved; Tanvi will cover the roadmap review.");
        managerApproves(demo, "gaurav.sethi", submit(demo, "gaurav.sethi", "CL", demo.ahead(3), 1, FULL_DAY,
                "Car service and registration renewal"), null);
        managerApproves(demo, "anjali.mishra", submit(demo, "anjali.mishra", "SL", demo.ahead(5), 2, FULL_DAY,
                "Scheduled minor surgery"), "Get well soon.");
        managerApproves(demo, "lakshmi.subramanian", submit(demo, "lakshmi.subramanian", "EL", demo.ahead(9), 1,
                FULL_DAY, "Personal day"), null);
        managerApproves(demo, "kavya.reddy", submit(demo, "kavya.reddy", "CL", demo.ahead(2), 1, SECOND_HALF,
                "Visa appointment in the afternoon"), null);

        AuthenticatedUser hr = demo.person(DemoRoster.HR);
        run(hr, () -> balances.adjust(hr, new AdjustmentRequest(demo.person("farhan.qureshi").employeeId(),
                demo.type("EL").getId(), demo.today.getYear(), new BigDecimal("2.00"),
                "Long-service award: two extra days of earned leave for five years with Meridian.")));
        settleBalances(demo, demo.today.getYear());
    }

    /** Creates every balance of the year with the allocations and accruals due by today. */
    private void settleBalances(DemoContext demo, int year) {
        demo.people.values().forEach(person -> entitlements.refresh(person.employeeId(), year, demo.leaveTypes()));
    }

    private long replaySubmission(DemoContext demo, History history, LocalDate start, LocalDate end) {
        AuthenticatedUser applicant = demo.person(history.who());
        LeaveType type = demo.type(history.type());
        Employee employee = employees.findWithDetailsById(applicant.employeeId()).orElseThrow();
        BigDecimal days = LeaveDuration.of(start, end, history.session(), employee.getWorkSchedule(),
                calendar.holidaysBetween(start, end)).days();
        return as(applicant, () -> {
            var balance = entitlements.lockFor(employee.getId(), type, start.getYear());
            LeaveRequest request = requests.saveAndFlush(new LeaveRequest(employee, type, start, end,
                    history.session(), days, history.reason(), demo.now));
            poster.post(balance, LedgerEntryType.RESERVE, days, request.getId(), applicant.userId(),
                    "Reserved for leave request " + request.getId(), null);
            approvals.record(request.getId(), applicant.userId(), ActingRole.EMPLOYEE, LeaveAction.SUBMIT, null,
                    LeaveStatus.PENDING_MANAGER, null);
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("status", LeaveStatus.PENDING_MANAGER.name());
            after.put("startDate", start.toString());
            after.put("endDate", end.toString());
            after.put("days", days);
            after.put("actingRole", ActingRole.EMPLOYEE.name());
            audit.record(AuditCategory.LEAVE, "LEAVE_SUBMIT", "LeaveRequest", request.getId(),
                    "submit: " + employee.getFullName() + "'s " + type.getName() + " request from " + start + " to "
                            + end, null, after);
            return request.getId();
        });
    }

    private long submit(DemoContext demo, String who, String preferredType, LocalDate start, int days,
            LeaveSession session, String reason) {
        LocalDate[] dates = session == FULL_DAY ? demo.span(start, days) : new LocalDate[] {start, start};
        // Next year's monthly accruals have not started yet, so leave that lands there is taken unpaid.
        String code = dates[0].getYear() > demo.today.getYear() ? "UL" : preferredType;
        AuthenticatedUser applicant = demo.person(who);
        return as(applicant, () -> workflow.submit(applicant, new SubmitRequest(demo.type(code).getId(), dates[0],
                dates[1], session, reason)));
    }

    private void managerApproves(DemoContext demo, String who, long id, String remarks) {
        AuthenticatedUser manager = demo.person(DemoRoster.find(who).manager());
        run(manager, () -> workflow.approve(manager, id, version(id), remarks));
    }

    private void approveBoth(DemoContext demo, String who, long id) {
        managerApproves(demo, who, id, null);
        AuthenticatedUser hr = demo.person(hrReviewer(who));
        run(hr, () -> workflow.approve(hr, id, version(id), null));
    }

    /**
     * The HR stage needs someone other than the applicant and the manager-stage approver. Sanjay's own requests
     * leave no eligible HR user (Neha is his manager), so the administrator decides them as HR.
     */
    private static String hrReviewer(String who) {
        String manager = DemoRoster.find(who).manager();
        return Stream.of(DemoRoster.HR, DemoRoster.HR2)
                .filter(hr -> !hr.equals(who) && !hr.equals(manager))
                .findFirst().orElse(DemoRoster.ADMIN);
    }

    private int version(long id) {
        return requests.findById(id).orElseThrow().getVersion();
    }

    /** Sick leave is applied for after returning; planned leave about a week ahead. */
    private static Timeline timeline(DemoContext demo, long id, String type, LocalDate start, LocalDate end) {
        Instant submitted = "SL".equals(type)
                ? demo.at(end.plusDays(1), demo.around(LocalTime.of(9, 40), 40))
                : demo.at(start.minusDays(6 + demo.random.nextInt(8)), demo.around(LocalTime.of(10, 0), 300));
        Instant manager = submitted.plus(Duration.ofMinutes(90 + demo.random.nextInt(1000)));
        return new Timeline(id, submitted, manager, manager.plus(Duration.ofMinutes(60 + demo.random.nextInt(1200))));
    }

    private void backdate(Timeline t) {
        OffsetDateTime submitted = utc(t.submitted());
        OffsetDateTime manager = utc(t.managerApproved());
        OffsetDateTime hr = utc(t.hrApproved());
        jdbc.sql("UPDATE leave_request SET submitted_at = ?, decided_at = ?, updated_at = ? WHERE id = ?")
                .params(submitted, hr, hr, t.requestId()).update();
        jdbc.sql("""
                        UPDATE leave_approval SET created_at = CASE WHEN action = 'SUBMIT' THEN ?
                            WHEN acting_role = 'MANAGER' THEN ? ELSE ? END
                        WHERE request_id = ?""")
                .params(submitted, manager, hr, t.requestId()).update();
        jdbc.sql("""
                        UPDATE audit_log SET created_at = CASE action WHEN 'LEAVE_SUBMIT' THEN ?
                            WHEN 'LEAVE_MANAGER_APPROVE' THEN ? ELSE ? END
                        WHERE entity_type = 'LeaveRequest' AND entity_id = ?""")
                .params(submitted, manager, hr, Long.toString(t.requestId())).update();
        jdbc.sql("""
                        UPDATE notification SET
                            created_at = CASE WHEN dedupe_key LIKE '%:MANAGER_APPROVE:%' THEN ? ELSE ? END,
                            read_at = CASE WHEN dedupe_key LIKE '%:MANAGER_APPROVE:%' THEN ? ELSE ? END
                        WHERE dedupe_key LIKE ?""")
                .params(manager, hr, manager.plusHours(1), hr.plusHours(1), "leave:" + t.requestId() + ":%")
                .update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
