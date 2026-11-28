package com.leavedesk.employee;

import java.time.Instant;
import java.time.LocalDate;

import com.leavedesk.department.Department;
import com.leavedesk.schedule.WorkSchedule;
import com.leavedesk.user.UserAccount;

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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** The HR record of a person. Every user account has exactly one employee record. */
@Entity
@Table(name = "employee")
public class Employee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private UserAccount user;

    private String employeeCode;
    private String firstName;
    private String lastName;
    private String designation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id")
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private Employee manager;

    private LocalDate joiningDate;
    private LocalDate exitDate;

    @Enumerated(EnumType.STRING)
    private EmploymentType employmentType = EmploymentType.FULL_TIME;

    @Enumerated(EnumType.STRING)
    private EmployeeStatus status = EmployeeStatus.ACTIVE;

    @Column(name = "leave_policy_id")
    private Long leavePolicyId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "work_schedule_id")
    private WorkSchedule workSchedule;

    private String phone;
    private LocalDate dateOfBirth;
    private String address;
    private String emergencyContactName;
    private String emergencyContactPhone;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    @Version
    private int version;

    protected Employee() {
    }

    public Employee(UserAccount user, String employeeCode, String firstName, String lastName, String designation,
            Department department, LocalDate joiningDate, Long leavePolicyId, WorkSchedule workSchedule) {
        this.user = user;
        this.employeeCode = employeeCode;
        this.firstName = firstName;
        this.lastName = lastName;
        this.designation = designation;
        this.department = department;
        this.joiningDate = joiningDate;
        this.leavePolicyId = leavePolicyId;
        this.workSchedule = workSchedule;
    }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    public boolean isActive() {
        return status == EmployeeStatus.ACTIVE;
    }

    public Long getId() { return id; }
    public UserAccount getUser() { return user; }
    public String getEmployeeCode() { return employeeCode; }
    public void setEmployeeCode(String employeeCode) { this.employeeCode = employeeCode; touch(); }
    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; touch(); }
    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; touch(); }
    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; touch(); }
    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; touch(); }
    public Employee getManager() { return manager; }
    public void setManager(Employee manager) { this.manager = manager; touch(); }
    public LocalDate getJoiningDate() { return joiningDate; }
    public void setJoiningDate(LocalDate joiningDate) { this.joiningDate = joiningDate; touch(); }
    public LocalDate getExitDate() { return exitDate; }
    public void setExitDate(LocalDate exitDate) { this.exitDate = exitDate; touch(); }
    public EmploymentType getEmploymentType() { return employmentType; }
    public void setEmploymentType(EmploymentType employmentType) { this.employmentType = employmentType; touch(); }
    public EmployeeStatus getStatus() { return status; }
    public void setStatus(EmployeeStatus status) { this.status = status; touch(); }
    public Long getLeavePolicyId() { return leavePolicyId; }
    public void setLeavePolicyId(Long leavePolicyId) { this.leavePolicyId = leavePolicyId; touch(); }
    public WorkSchedule getWorkSchedule() { return workSchedule; }
    public void setWorkSchedule(WorkSchedule workSchedule) { this.workSchedule = workSchedule; touch(); }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; touch(); }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(LocalDate dateOfBirth) { this.dateOfBirth = dateOfBirth; touch(); }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; touch(); }
    public String getEmergencyContactName() { return emergencyContactName; }
    public void setEmergencyContactName(String name) { this.emergencyContactName = name; touch(); }
    public String getEmergencyContactPhone() { return emergencyContactPhone; }
    public void setEmergencyContactPhone(String phone) { this.emergencyContactPhone = phone; touch(); }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public int getVersion() { return version; }

    private void touch() {
        updatedAt = Instant.now();
    }
}
