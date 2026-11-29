package com.leavedesk.demo;

import static com.leavedesk.demo.DemoContext.run;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.leavedesk.auth.PasswordPolicy;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.employee.Employee;
import com.leavedesk.user.UserAccountRepository;
import com.leavedesk.user.service.UserAdminService;

/**
 * Seeds the fictional organisation "Meridian Systems Pvt. Ltd." for demonstrations, only when APP_SEED_DEMO=true.
 * Every account shares DEMO_PASSWORD. Data is created through the real services wherever the rules allow, so
 * balances, ledger, approval history, notifications and audit entries are genuine. The whole run is one
 * transaction, and it does nothing once the demo administrator exists, so restarts never duplicate data.
 */
@Component
class DemoSeeder {

    static final String ADMIN_EMAIL = DemoRoster.ADMIN + DemoRoster.DOMAIN;
    private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);

    private final DemoOrganisation organisation;
    private final DemoLeave leave;
    private final DemoAttendance attendance;
    private final UserAdminService userAdmin;
    private final UserAccountRepository users;
    private final PasswordEncoder encoder;
    private final TransactionTemplate transactions;
    private final OrgTime time;
    private final boolean enabled;
    private final String password;

    DemoSeeder(DemoOrganisation organisation, DemoLeave leave, DemoAttendance attendance, UserAdminService userAdmin,
            UserAccountRepository users, PasswordEncoder encoder, TransactionTemplate transactions, OrgTime time,
            @Value("${app.demo.enabled:false}") boolean enabled, @Value("${app.demo.password:}") String password) {
        this.organisation = organisation;
        this.leave = leave;
        this.attendance = attendance;
        this.userAdmin = userAdmin;
        this.users = users;
        this.encoder = encoder;
        this.transactions = transactions;
        this.time = time;
        this.enabled = enabled;
        this.password = password;
    }

    @EventListener(ApplicationReadyEvent.class)
    void onReady() {
        if (enabled) {
            seed(password);
        }
    }

    /**
     * @return true if the demo organisation was created, false if it already existed
     * @throws IllegalStateException if the password is missing or breaks the password policy for any demo account
     *         (startup then fails; the message never contains the password)
     */
    boolean seed(String demoPassword) {
        requireAcceptable(demoPassword);
        Boolean created = transactions.execute(status -> {
            if (users.existsByEmail(ADMIN_EMAIL)) {
                return false;
            }
            log.info("Seeding the demo organisation {}", DemoRoster.ORGANISATION);
            DemoContext demo = organisation.configure();
            List<Employee> staff = organisation.createPeople(demo, encoder.encode(demoPassword));
            organisation.createHolidays(demo);
            leave.seedHistory(demo);
            leave.seedCurrent(demo);
            attendance.seed(demo, staff);
            AuthenticatedUser admin = demo.person(DemoRoster.ADMIN);
            run(admin, () -> userAdmin.setActive(demo.person(DemoRoster.FORMER).userId(), false, admin.userId()));
            return true;
        });
        time.refresh();
        if (Boolean.TRUE.equals(created)) {
            log.info("Seeded the demo organisation; sign in as {} with DEMO_PASSWORD", ADMIN_EMAIL);
        } else {
            log.info("The demo organisation already exists; nothing was seeded");
        }
        return Boolean.TRUE.equals(created);
    }

    private static void requireAcceptable(String demoPassword) {
        if (demoPassword == null || demoPassword.isBlank()) {
            throw new IllegalStateException("DEMO_PASSWORD must be set when APP_SEED_DEMO is true.");
        }
        for (DemoRoster.Person person : DemoRoster.PEOPLE) {
            PasswordPolicy.violation(demoPassword, person.email()).ifPresent(problem -> {
                throw new IllegalStateException("DEMO_PASSWORD breaks the password policy for " + person.email()
                        + ": " + problem);
            });
        }
    }

    /** The part of the employee's email before the @, which is the person's key in {@link DemoRoster}. */
    static String keyOf(Employee employee) {
        String email = employee.getUser().getEmail();
        return email.substring(0, email.indexOf('@'));
    }
}
