package com.leavedesk.demo;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import com.leavedesk.employee.EmploymentType;
import com.leavedesk.holiday.HolidayType;
import com.leavedesk.user.Role;

/** The fictional organisation the demo seeder creates: departments, people and holidays. */
final class DemoRoster {

    static final String ORGANISATION = "Meridian Systems Pvt. Ltd.";
    static final String ADDRESS = "No. 42, 3rd Cross, 100 Feet Road, Indiranagar, Bengaluru, Karnataka 560038";
    static final String TIME_ZONE = "Asia/Kolkata";
    static final String DOMAIN = "@meridian.example";

    static final String ADMIN = "admin";
    static final String HR = "hr";
    static final String HR2 = "hr2";
    static final String MANAGER = "manager";
    static final String EMPLOYEE = "employee";
    /** Leaves the organisation at the end of seeding, keeping their history. */
    static final String FORMER = "nikhil.saxena";

    private DemoRoster() {
    }

    record Department(String code, String name, String description) {
    }

    /**
     * @param key the part of the email address before the @, also used to refer to the person in scenarios
     * @param joinedMonthsAgo the joining date is this many months before the seeding date, so people who joined in
     *        the current year show pro-rated allocations whenever the demo is seeded
     */
    record Person(String key, String code, String firstName, String lastName, String designation, String department,
            String manager, Set<Role> roles, int joinedMonthsAgo, EmploymentType type) {

        String email() {
            return key + DOMAIN;
        }
    }

    record DemoHoliday(LocalDate date, String name, HolidayType type) {
    }

    static final List<Department> DEPARTMENTS = List.of(
            new Department("ENG", "Engineering", "Product engineering, quality, infrastructure and IT"),
            new Department("PRD", "Product & Design", "Product management, research and design"),
            new Department("SALES", "Sales", "New business, key accounts and pre-sales"),
            new Department("FIN", "Finance", "Accounting, payroll and financial planning"),
            new Department("PEOPLE", "People Operations", "HR, talent acquisition, learning and facilities"));

    /** Managers come before their reports. The administrator is first because every other record needs an actor. */
    static final List<Person> PEOPLE = List.of(
            person(ADMIN, "MSP-1003", "Karthik", "Reddy", "IT Systems Administrator", "ENG", "rohan.mehta",
                    Set.of(Role.ADMIN), 52),
            person("rohan.mehta", "MSP-1001", "Rohan", "Mehta", "Vice President, Engineering", "ENG", null,
                    Set.of(Role.MANAGER), 96),
            person(MANAGER, "MSP-1002", "Priya", "Sharma", "Engineering Manager", "ENG", "rohan.mehta",
                    Set.of(Role.MANAGER), 71),
            person(EMPLOYEE, "MSP-1010", "Aarav", "Patel", "Software Engineer", "ENG", MANAGER, Set.of(), 26),
            person("ishaan.gupta", "MSP-1011", "Ishaan", "Gupta", "Senior Software Engineer", "ENG", MANAGER,
                    Set.of(), 44),
            person("divya.menon", "MSP-1012", "Divya", "Menon", "Software Engineer", "ENG", MANAGER, Set.of(), 33),
            person("rahul.nair", "MSP-1013", "Rahul", "Nair", "QA Engineer", "ENG", MANAGER, Set.of(), 29),
            person("sneha.joshi", "MSP-1014", "Sneha", "Joshi", "Software Engineer", "ENG", MANAGER, Set.of(), 5),
            person("aditya.kumar", "MSP-1015", "Aditya", "Kumar", "DevOps Engineer", "ENG", MANAGER, Set.of(), 38),
            person("pooja.bhat", "MSP-1016", "Pooja", "Bhat", "Frontend Engineer", "ENG", MANAGER, Set.of(), 21),
            person(FORMER, "MSP-1017", "Nikhil", "Saxena", "Software Engineer", "ENG", MANAGER, Set.of(), 35),
            person("lakshmi.subramanian", "MSP-1020", "Lakshmi", "Subramanian", "Principal Engineer", "ENG",
                    "rohan.mehta", Set.of(), 83),
            person("farhan.qureshi", "MSP-1021", "Farhan", "Qureshi", "Senior Software Engineer", "ENG",
                    "rohan.mehta", Set.of(), 62),
            person("kavya.reddy", "MSP-1022", "Kavya", "Reddy", "Data Engineer", "ENG", "rohan.mehta", Set.of(), 4),
            person("manish.tiwari", "MSP-1023", "Manish", "Tiwari", "Site Reliability Engineer", "ENG",
                    "rohan.mehta", Set.of(), 47),
            person("ananya.iyer", "MSP-2001", "Ananya", "Iyer", "Head of Product", "PRD", null, Set.of(Role.MANAGER),
                    77),
            person("siddharth.malhotra", "MSP-2010", "Siddharth", "Malhotra", "Product Manager", "PRD",
                    "ananya.iyer", Set.of(), 40),
            person("tanvi.deshpande", "MSP-2011", "Tanvi", "Deshpande", "UX Designer", "PRD", "ananya.iyer",
                    Set.of(), 31),
            person("arjun.pillai", "MSP-2012", "Arjun", "Pillai", "Product Designer", "PRD", "ananya.iyer", Set.of(),
                    24),
            person("meghna.sen", "MSP-2013", "Meghna", "Sen", "UX Researcher", "PRD", "ananya.iyer", Set.of(), 19),
            new Person("rohit.chawla", "MSP-2014", "Rohit", "Chawla", "Product Analyst Intern", "PRD", "ananya.iyer",
                    Set.of(), 3, EmploymentType.INTERN),
            person("ishita.banerjee", "MSP-2015", "Ishita", "Banerjee", "Visual Designer", "PRD", "ananya.iyer",
                    Set.of(), 15),
            person("vikram.singh", "MSP-3001", "Vikram", "Singh", "Head of Sales", "SALES", null, Set.of(Role.MANAGER),
                    88),
            person("neeraj.agarwal", "MSP-3010", "Neeraj", "Agarwal", "Account Executive", "SALES", "vikram.singh",
                    Set.of(), 36),
            person("shreya.kulkarni", "MSP-3011", "Shreya", "Kulkarni", "Sales Development Representative", "SALES",
                    "vikram.singh", Set.of(), 17),
            person("amit.choudhary", "MSP-3012", "Amit", "Choudhary", "Key Account Manager", "SALES",
                    "vikram.singh", Set.of(), 58),
            person("ritu.bansal", "MSP-3013", "Ritu", "Bansal", "Pre-sales Consultant", "SALES", "vikram.singh",
                    Set.of(), 27),
            person("harsh.vardhan", "MSP-3014", "Harsh", "Vardhan", "Account Executive", "SALES", "vikram.singh",
                    Set.of(), 2),
            person("nandini.rao", "MSP-3015", "Nandini", "Rao", "Inside Sales Executive", "SALES", "vikram.singh",
                    Set.of(), 13),
            person("gaurav.sethi", "MSP-3016", "Gaurav", "Sethi", "Regional Sales Manager", "SALES", "vikram.singh",
                    Set.of(), 49),
            person("suresh.krishnan", "MSP-4001", "Suresh", "Krishnan", "Finance Controller", "FIN", null,
                    Set.of(Role.MANAGER), 91),
            person("deepa.hegde", "MSP-4010", "Deepa", "Hegde", "Senior Accountant", "FIN", "suresh.krishnan",
                    Set.of(), 54),
            person("varun.shetty", "MSP-4011", "Varun", "Shetty", "Financial Analyst", "FIN", "suresh.krishnan",
                    Set.of(), 23),
            person("anjali.mishra", "MSP-4012", "Anjali", "Mishra", "Payroll Specialist", "FIN", "suresh.krishnan",
                    Set.of(), 42),
            person("kunal.jain", "MSP-4013", "Kunal", "Jain", "Accounts Executive", "FIN", "suresh.krishnan",
                    Set.of(), 11),
            person(HR, "MSP-5001", "Neha", "Kapoor", "Head of People Operations", "PEOPLE", null,
                    Set.of(Role.HR, Role.MANAGER), 80),
            person(HR2, "MSP-5010", "Sanjay", "Verma", "HR Executive", "PEOPLE", HR, Set.of(Role.HR), 30),
            person("fatima.sheikh", "MSP-5011", "Fatima", "Sheikh", "Talent Acquisition Specialist", "PEOPLE", HR,
                    Set.of(), 20),
            new Person("rakesh.yadav", "MSP-5012", "Rakesh", "Yadav", "Office Administrator", "PEOPLE", HR, Set.of(),
                    45, EmploymentType.CONTRACT),
            person("swati.pandey", "MSP-5013", "Swati", "Pandey", "Learning and Development Coordinator", "PEOPLE",
                    HR, Set.of(), 9));

    /**
     * Gazetted central government holidays, checked against the DoPT lists for each year, plus one organisational
     * holiday. Diwali 2026 falls on a Sunday, as notified.
     */
    static final List<DemoHoliday> HOLIDAYS = List.of(
            pub(2025, 1, 26, "Republic Day"), pub(2025, 3, 14, "Holi"), pub(2025, 4, 18, "Good Friday"),
            pub(2025, 8, 15, "Independence Day"), org(2025), pub(2025, 10, 2, "Gandhi Jayanti"),
            pub(2025, 10, 20, "Diwali (Deepavali)"), pub(2025, 12, 25, "Christmas Day"),
            pub(2026, 1, 26, "Republic Day"), pub(2026, 3, 4, "Holi"), pub(2026, 4, 3, "Good Friday"),
            pub(2026, 8, 15, "Independence Day"), org(2026), pub(2026, 10, 2, "Gandhi Jayanti"),
            pub(2026, 11, 8, "Diwali (Deepavali)"), pub(2026, 12, 25, "Christmas Day"),
            pub(2027, 1, 26, "Republic Day"), pub(2027, 3, 23, "Holi"), pub(2027, 3, 26, "Good Friday"),
            pub(2027, 8, 15, "Independence Day"), org(2027), pub(2027, 10, 2, "Gandhi Jayanti"),
            pub(2027, 10, 29, "Diwali (Deepavali)"), pub(2027, 12, 25, "Christmas Day"));

    static Person find(String key) {
        return PEOPLE.stream().filter(person -> person.key().equals(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown demo person " + key));
    }

    private static Person person(String key, String code, String firstName, String lastName, String designation,
            String department, String manager, Set<Role> roles, int joinedMonthsAgo) {
        return new Person(key, code, firstName, lastName, designation, department, manager, roles, joinedMonthsAgo,
                EmploymentType.FULL_TIME);
    }

    private static DemoHoliday pub(int year, int month, int day, String name) {
        return new DemoHoliday(LocalDate.of(year, month, day), name, HolidayType.PUBLIC);
    }

    private static DemoHoliday org(int year) {
        return new DemoHoliday(LocalDate.of(year, 9, 14), "Meridian Foundation Day", HolidayType.ORGANIZATIONAL);
    }
}
