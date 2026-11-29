package com.leavedesk.report;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;

import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import tools.jackson.databind.JsonNode;

/**
 * A hand-built fortnight, 2 to 13 November 2026, used by the exact-number report tests. Today is Saturday
 * 28 November 2026, so the whole period is in the past.
 *
 * <pre>
 * Calendar: weekend 7–8 Nov, holiday Tue 10 Nov ("Founders' Day") → 9 working days.
 * Schedule: 09:30–18:30, 15 minutes' grace, half day 4 h, full day 8 h.
 *
 * Engineering  Maya Iyer (manager)  present 2,3,4,5,6,9,11,12; approved CL 13
 *              Zoë Ñúñez → Maya    present 2; late 3 (09:52); half day 4 (left 14:00); open 5 (10:05, late);
 *                                   approved CL 6; worked Sat 7 (4 h); absent 9, 13; first-half CL 11 and
 *                                   present 14:00–18:30; present 12 (09:40, within grace)
 *              Arjun Mehta → Maya  present 2–6; pending SL 9 (absent); half day 11 (09:46–17:00, late, early);
 *                                   approved EL 12–17 (4 days stored, crosses the period end)
 *              Dev Rao → Maya      inactive, left 5 Nov; present 2, 3; absent 4, 5
 *              Farah Khan → Maya   inactive, left 30 Oct; no activity, so never listed
 * Sales        Carla Mendes        joined 4 Nov; present 4, 5, 6 (09:58, late, 8 h 32 min), 11, 12, 13; short day 9
 *                                   (09:30–13:00)
 * People       Adam Admin, Hema Rao (HR): no attendance, absent all 9 days
 * </pre>
 */
public abstract class NovemberFixture extends ReportIntegrationTest {

    protected static final LocalDate TODAY = LocalDate.of(2026, 11, 28);
    protected static final String FROM = "2026-11-02";
    protected static final String TO = "2026-11-13";

    protected Department engineering;
    protected Department sales;
    protected Department people;
    protected Person admin;
    protected Person hr;
    protected Person maya;
    protected Person zoe;
    protected Person arjun;
    protected Person carla;
    protected Person dev;
    protected Person farah;
    protected long zoeRejected;
    protected long arjunEarned;
    protected long arjunSick;

    @BeforeEach
    void buildNovember() {
        at(TODAY, "10:00");
        engineering = data.department("ENG", "Engineering");
        sales = data.department("SAL", "Sales");
        people = data.department("PPL", "People");
        LocalDate longAgo = LocalDate.of(2024, 1, 1);
        admin = person(people, null, longAgo, "Adam", "Admin", Role.ADMIN);
        hr = person(people, null, longAgo, "Hema", "Rao", Role.HR);
        maya = person(engineering, null, longAgo, "Maya", "Iyer", Role.MANAGER);
        zoe = person(engineering, maya, longAgo, "Zoë", "Ñúñez");
        arjun = person(engineering, maya, longAgo, "Arjun", "Mehta");
        carla = person(sales, null, nov(4), "Carla", "Mendes");
        dev = person(engineering, maya, longAgo, "Dev", "Rao");
        farah = person(engineering, maya, longAgo, "Farah", "Khan");
        leaveEmployment(dev, nov(5));
        leaveEmployment(farah, LocalDate.of(2026, 10, 30));
        holiday(nov(10), "Founders' Day");

        present(maya, nov(2), nov(3), nov(4), nov(5), nov(6), nov(9), nov(11), nov(12));
        leave(maya, "CL", nov(13), nov(13), "FULL_DAY", "1", "APPROVED");

        present(zoe, nov(2));
        record(zoe, nov(3), "09:52", "18:40", "PRESENT", true, false);
        record(zoe, nov(4), "09:30", "14:00", "HALF_DAY", false, true);
        record(zoe, nov(5), "10:05", null, null, true, false);
        leave(zoe, "CL", nov(6), nov(6), "FULL_DAY", "1", "APPROVED");
        record(zoe, nov(7), "10:00", "14:00", "WORKED_HOLIDAY", false, false);
        leave(zoe, "CL", nov(11), nov(11), "FIRST_HALF", "0.5", "APPROVED");
        record(zoe, nov(11), "14:00", "18:30", "PRESENT", false, false);
        record(zoe, nov(12), "09:40", "18:30", "PRESENT", false, false);
        zoeRejected = leave(zoe, "CL", nov(20), nov(20), "FULL_DAY", "1", "REJECTED_BY_MANAGER");

        present(arjun, nov(2), nov(3), nov(4), nov(5), nov(6));
        arjunSick = leave(arjun, "SL", nov(9), nov(9), "FULL_DAY", "1", "PENDING_MANAGER");
        record(arjun, nov(11), "09:46", "17:00", "HALF_DAY", true, true);
        arjunEarned = leave(arjun, "EL", nov(12), nov(17), "FULL_DAY", "4", "APPROVED");

        present(dev, nov(2), nov(3));

        present(carla, nov(4), nov(5), nov(11), nov(12), nov(13));
        record(carla, nov(6), "09:58", "18:30", "PRESENT", true, false);
        record(carla, nov(9), "09:30", "13:00", "SHORT_DAY", false, true);

        approval(zoeRejected, zoe, "EMPLOYEE", "SUBMIT", null, "PENDING_MANAGER", null, ist(nov(2), "00:15"));
        approval(arjunEarned, arjun, "EMPLOYEE", "SUBMIT", null, "PENDING_MANAGER", null, ist(nov(3), "10:00"));
        approval(arjunEarned, maya, "MANAGER", "APPROVE", "PENDING_MANAGER", "PENDING_HR", "Enjoy the break",
                ist(nov(3), "15:00"));
        approval(arjunEarned, hr, "HR", "APPROVE", "PENDING_HR", "APPROVED", null, ist(nov(4), "11:00"));
        approval(arjunSick, arjun, "EMPLOYEE", "SUBMIT", null, "PENDING_MANAGER", null, ist(nov(8), "09:00"));
        approval(zoeRejected, maya, "MANAGER", "REJECT", "PENDING_MANAGER", "REJECTED_BY_MANAGER",
                "Team offsite, please reschedule", ist(nov(13), "23:30"));
        long mayaLeave = jdbc.sql("SELECT id FROM leave_request WHERE employee_id = ?").param(maya.employeeId())
                .query(Long.class).single();
        approval(mayaLeave, maya, "EMPLOYEE", "SUBMIT", null, "PENDING_HR", null, ist(nov(1), "23:59"));
        approval(mayaLeave, hr, "HR", "APPROVE", "PENDING_HR", "APPROVED", null, ist(nov(14), "00:10"));

        balance(zoe, "CL", 2026, "11", "0", "0", "1.5", "0");
        balance(zoe, "CL", 2025, "12", "0", "0", "12", "0");
        balance(arjun, "SL", 2026, "10", "0", "0", "0", "1");
        balance(arjun, "EL", 2026, "13.75", "5", "-1", "4", "0");
        balance(arjun, "UL", 2026, "0", "0", "0", "2", "0");
        balance(maya, "CL", 2026, "11", "0", "0", "1", "0");
        balance(dev, "CL", 2026, "10", "0", "0", "0", "0");
    }

    protected static LocalDate nov(int day) {
        return LocalDate.of(2026, 11, day);
    }

    protected Report fortnight(Person viewer, String type, String... params) throws Exception {
        String[] all = new String[params.length + 4];
        all[0] = "from";
        all[1] = FROM;
        all[2] = "to";
        all[3] = TO;
        System.arraycopy(params, 0, all, 4, params.length);
        return new Report(report(viewer, type, all));
    }

    /** A report response with shortcuts for its rows and summary. */
    protected record Report(JsonNode json) {

        List<List<String>> rows() {
            return ReportIntegrationTest.rows(json);
        }

        List<String> summary() {
            return ReportIntegrationTest.summary(json);
        }

        List<String> column(String key) {
            return ReportIntegrationTest.column(json, key);
        }
    }
}
