INSERT INTO org_setting (id, name) VALUES (1, 'LeaveDesk');

INSERT INTO role (code, name, description, rank) VALUES
    ('EMPLOYEE', 'Employee',      'Self-service access to profile, attendance, leave and personal reports', 1),
    ('MANAGER',  'Manager',       'Reviews leave and attendance for direct reports',                       2),
    ('HR',       'HR',            'Final leave approval, policies, holidays, attendance and organisation reports', 3),
    ('ADMIN',    'Administrator', 'User accounts, roles, departments, settings and the full audit log',   4);

INSERT INTO permission (code, description) VALUES
    ('SELF_SERVICE',          'Use the personal dashboard, profile, attendance, leave and reports'),
    ('TEAM_VIEW',             'View direct reports, their attendance, leave and team calendar'),
    ('LEAVE_APPROVE_MANAGER', 'Approve or reject leave requests from direct reports'),
    ('REPORT_TEAM',           'Generate reports for direct reports'),
    ('EMPLOYEE_VIEW_ALL',     'View every employee record'),
    ('EMPLOYEE_MANAGE',       'Create and edit employee records'),
    ('LEAVE_VIEW_ALL',        'View every leave request and balance'),
    ('LEAVE_APPROVE_HR',      'Give final approval or rejection to leave requests'),
    ('ATTENDANCE_MANAGE',     'Edit attendance and review correction and comp-off requests'),
    ('POLICY_MANAGE',         'Manage leave types, policies and allocations'),
    ('BALANCE_ADJUST',        'Adjust leave balances with a recorded reason'),
    ('HOLIDAY_MANAGE',        'Create, edit and delete holidays'),
    ('REPORT_ORG',            'Generate organisation-wide reports'),
    ('AUDIT_VIEW',            'View the audit history for leave, attendance, balances, policies and employees'),
    ('AUDIT_VIEW_ALL',        'View the complete audit log'),
    ('USER_MANAGE',           'Create, activate and deactivate user accounts and issue password reset links'),
    ('ROLE_ASSIGN',           'Assign roles to user accounts'),
    ('DEPARTMENT_MANAGE',     'Create and edit departments'),
    ('SETTINGS_MANAGE',       'Change organisation settings and work schedules');

INSERT INTO role_permission (role_code, permission_code) VALUES
    ('EMPLOYEE', 'SELF_SERVICE'),
    ('MANAGER',  'TEAM_VIEW'),
    ('MANAGER',  'LEAVE_APPROVE_MANAGER'),
    ('MANAGER',  'REPORT_TEAM'),
    ('HR',       'EMPLOYEE_VIEW_ALL'),
    ('HR',       'EMPLOYEE_MANAGE'),
    ('HR',       'LEAVE_VIEW_ALL'),
    ('HR',       'LEAVE_APPROVE_HR'),
    ('HR',       'ATTENDANCE_MANAGE'),
    ('HR',       'POLICY_MANAGE'),
    ('HR',       'BALANCE_ADJUST'),
    ('HR',       'HOLIDAY_MANAGE'),
    ('HR',       'REPORT_ORG'),
    ('HR',       'AUDIT_VIEW'),
    ('ADMIN',    'EMPLOYEE_VIEW_ALL'),
    ('ADMIN',    'EMPLOYEE_MANAGE'),
    ('ADMIN',    'REPORT_ORG'),
    ('ADMIN',    'AUDIT_VIEW'),
    ('ADMIN',    'AUDIT_VIEW_ALL'),
    ('ADMIN',    'USER_MANAGE'),
    ('ADMIN',    'ROLE_ASSIGN'),
    ('ADMIN',    'DEPARTMENT_MANAGE'),
    ('ADMIN',    'SETTINGS_MANAGE');

INSERT INTO work_schedule (name, start_time, end_time, grace_minutes, half_day_minutes, full_day_minutes, working_days, is_default)
VALUES ('General shift', '09:30', '18:30', 15, 240, 480, 31, TRUE);

INSERT INTO leave_type (code, name, description, paid, requires_balance, allow_half_day, max_backdate_days,
                        max_consecutive_days, comp_off, color, sort_order) VALUES
    ('CL', 'Casual leave',       'Short personal absences planned in advance',            TRUE,  TRUE,  TRUE, 0, 3,    FALSE, '#2563eb', 1),
    ('SL', 'Sick leave',         'Illness or medical appointments; may be applied after the fact', TRUE, TRUE, TRUE, 7, NULL, FALSE, '#e11d48', 2),
    ('EL', 'Earned leave',       'Planned vacation that accrues monthly',                  TRUE,  TRUE,  TRUE, 0, 15,   FALSE, '#7c3aed', 3),
    ('CO', 'Compensatory leave', 'Credited for approved work on holidays and weekends',    TRUE,  TRUE,  TRUE, 0, NULL, TRUE,  '#d97706', 4),
    ('UL', 'Unpaid leave',       'Leave without pay when other balances are exhausted',    FALSE, FALSE, TRUE, 0, 30,   FALSE, '#475569', 5);

INSERT INTO leave_policy (name, description, is_default)
VALUES ('Standard policy', 'Default allocation for full-time employees', TRUE);

INSERT INTO leave_policy_rule (policy_id, leave_type_id, annual_quota, accrual, carry_forward_cap, effective_from)
SELECT p.id, t.id, r.quota, r.accrual, r.carry, DATE '2020-01-01'
FROM leave_policy p
CROSS JOIN (VALUES ('CL', 12.00, 'MONTHLY', 0.00),
                   ('SL', 10.00, 'ANNUAL',  0.00),
                   ('EL', 15.00, 'MONTHLY', 30.00),
                   ('CO', 0.00,  'NONE',    0.00),
                   ('UL', 0.00,  'NONE',    0.00)) AS r (code, quota, accrual, carry)
JOIN leave_type t ON t.code = r.code
WHERE p.is_default;
