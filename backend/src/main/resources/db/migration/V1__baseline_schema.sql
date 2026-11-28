CREATE EXTENSION IF NOT EXISTS citext;
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- Organisation-wide settings: exactly one row.
CREATE TABLE org_setting (
    id                       SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    name                     VARCHAR(120) NOT NULL,
    address                  VARCHAR(300),
    timezone                 VARCHAR(64)  NOT NULL DEFAULT 'Asia/Kolkata',
    holiday_reminder_days    SMALLINT     NOT NULL DEFAULT 3  CHECK (holiday_reminder_days BETWEEN 0 AND 30),
    correction_window_days   SMALLINT     NOT NULL DEFAULT 30 CHECK (correction_window_days BETWEEN 1 AND 90),
    comp_off_validity_days   SMALLINT     NOT NULL DEFAULT 90 CHECK (comp_off_validity_days BETWEEN 1 AND 365),
    recalc_on_holiday_change BOOLEAN      NOT NULL DEFAULT TRUE,
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version                  INTEGER      NOT NULL DEFAULT 0
);

CREATE TABLE app_user (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email                CITEXT       NOT NULL UNIQUE,
    password_hash        VARCHAR(100) NOT NULL,
    active               BOOLEAN      NOT NULL DEFAULT TRUE,
    must_change_password BOOLEAN      NOT NULL DEFAULT FALSE,
    last_login_at        TIMESTAMPTZ,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version              INTEGER      NOT NULL DEFAULT 0
);

CREATE TABLE role (
    code        VARCHAR(20)  PRIMARY KEY,
    name        VARCHAR(40)  NOT NULL,
    description VARCHAR(200) NOT NULL,
    rank        SMALLINT     NOT NULL UNIQUE
);

CREATE TABLE permission (
    code        VARCHAR(40)  PRIMARY KEY,
    description VARCHAR(200) NOT NULL
);

CREATE TABLE role_permission (
    role_code       VARCHAR(20) NOT NULL REFERENCES role (code),
    permission_code VARCHAR(40) NOT NULL REFERENCES permission (code),
    PRIMARY KEY (role_code, permission_code)
);
CREATE INDEX idx_role_permission_permission ON role_permission (permission_code);

CREATE TABLE user_role (
    user_id   BIGINT      NOT NULL REFERENCES app_user (id),
    role_code VARCHAR(20) NOT NULL REFERENCES role (code),
    PRIMARY KEY (user_id, role_code)
);
CREATE INDEX idx_user_role_role ON user_role (role_code);

CREATE TABLE work_schedule (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name             VARCHAR(80) NOT NULL UNIQUE,
    start_time       TIME        NOT NULL,
    end_time         TIME        NOT NULL,
    grace_minutes    SMALLINT    NOT NULL DEFAULT 15 CHECK (grace_minutes BETWEEN 0 AND 120),
    half_day_minutes SMALLINT    NOT NULL DEFAULT 240,
    full_day_minutes SMALLINT    NOT NULL DEFAULT 480,
    -- Bit mask of working days: Monday = 1, Tuesday = 2, ... Sunday = 64.
    working_days     SMALLINT    NOT NULL DEFAULT 31 CHECK (working_days BETWEEN 1 AND 127),
    is_default       BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    version          INTEGER     NOT NULL DEFAULT 0,
    CHECK (end_time > start_time),
    CHECK (half_day_minutes > 0 AND full_day_minutes > half_day_minutes)
);
CREATE UNIQUE INDEX uq_work_schedule_default ON work_schedule (is_default) WHERE is_default;

CREATE TABLE leave_type (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                 VARCHAR(10)  NOT NULL UNIQUE CHECK (code ~ '^[A-Z][A-Z0-9_]{1,9}$'),
    name                 VARCHAR(60)  NOT NULL UNIQUE,
    description          VARCHAR(300),
    paid                 BOOLEAN      NOT NULL DEFAULT TRUE,
    requires_balance     BOOLEAN      NOT NULL DEFAULT TRUE,
    allow_half_day       BOOLEAN      NOT NULL DEFAULT TRUE,
    max_backdate_days    SMALLINT     NOT NULL DEFAULT 0 CHECK (max_backdate_days BETWEEN 0 AND 90),
    max_consecutive_days SMALLINT     CHECK (max_consecutive_days > 0),
    comp_off             BOOLEAN      NOT NULL DEFAULT FALSE,
    color                VARCHAR(7)   NOT NULL CHECK (color ~ '^#[0-9a-fA-F]{6}$'),
    active               BOOLEAN      NOT NULL DEFAULT TRUE,
    sort_order           SMALLINT     NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version              INTEGER      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_leave_type_comp_off ON leave_type (comp_off) WHERE comp_off;

CREATE TABLE leave_policy (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(80)  NOT NULL UNIQUE,
    description VARCHAR(300),
    is_default  BOOLEAN      NOT NULL DEFAULT FALSE,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version     INTEGER      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_leave_policy_default ON leave_policy (is_default) WHERE is_default;

CREATE TABLE leave_policy_rule (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    policy_id         BIGINT       NOT NULL REFERENCES leave_policy (id),
    leave_type_id     BIGINT       NOT NULL REFERENCES leave_type (id),
    annual_quota      NUMERIC(6,2) NOT NULL CHECK (annual_quota >= 0 AND annual_quota <= 365),
    accrual           VARCHAR(10)  NOT NULL CHECK (accrual IN ('ANNUAL', 'MONTHLY', 'NONE')),
    carry_forward_cap NUMERIC(6,2) NOT NULL DEFAULT 0 CHECK (carry_forward_cap >= 0),
    effective_from    DATE         NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (policy_id, leave_type_id, effective_from)
);
CREATE INDEX idx_policy_rule_type ON leave_policy_rule (leave_type_id);

CREATE TABLE department (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code             VARCHAR(10)  NOT NULL UNIQUE CHECK (code ~ '^[A-Z][A-Z0-9]{1,9}$'),
    name             CITEXT       NOT NULL UNIQUE,
    description      VARCHAR(300),
    head_employee_id BIGINT,
    active           BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version          INTEGER      NOT NULL DEFAULT 0
);

CREATE TABLE employee (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id                 BIGINT       NOT NULL UNIQUE REFERENCES app_user (id),
    employee_code           VARCHAR(20)  NOT NULL UNIQUE CHECK (employee_code ~ '^[A-Z0-9-]{3,20}$'),
    first_name              VARCHAR(60)  NOT NULL,
    last_name               VARCHAR(60)  NOT NULL,
    designation             VARCHAR(80)  NOT NULL,
    department_id           BIGINT       NOT NULL REFERENCES department (id),
    manager_id              BIGINT       REFERENCES employee (id),
    joining_date            DATE         NOT NULL,
    exit_date               DATE,
    employment_type         VARCHAR(12)  NOT NULL DEFAULT 'FULL_TIME'
                                         CHECK (employment_type IN ('FULL_TIME', 'PART_TIME', 'CONTRACT', 'INTERN')),
    status                  VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    leave_policy_id         BIGINT       NOT NULL REFERENCES leave_policy (id),
    work_schedule_id        BIGINT       NOT NULL REFERENCES work_schedule (id),
    phone                   VARCHAR(20),
    date_of_birth           DATE,
    address                 VARCHAR(300),
    emergency_contact_name  VARCHAR(100),
    emergency_contact_phone VARCHAR(20),
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version                 INTEGER      NOT NULL DEFAULT 0,
    CHECK (manager_id IS NULL OR manager_id <> id),
    CHECK (exit_date IS NULL OR exit_date >= joining_date)
);
CREATE INDEX idx_employee_department ON employee (department_id);
CREATE INDEX idx_employee_manager ON employee (manager_id);
CREATE INDEX idx_employee_policy ON employee (leave_policy_id);
CREATE INDEX idx_employee_schedule ON employee (work_schedule_id);
CREATE INDEX idx_employee_status ON employee (status);
CREATE INDEX idx_employee_name ON employee (lower(first_name || ' ' || last_name));

ALTER TABLE department
    ADD CONSTRAINT fk_department_head FOREIGN KEY (head_employee_id) REFERENCES employee (id);
CREATE INDEX idx_department_head ON department (head_employee_id);

CREATE TABLE holiday (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    holiday_date DATE         NOT NULL UNIQUE,
    name         VARCHAR(80)  NOT NULL,
    type         VARCHAR(16)  NOT NULL CHECK (type IN ('PUBLIC', 'ORGANIZATIONAL')),
    description  VARCHAR(300),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version      INTEGER      NOT NULL DEFAULT 0
);

CREATE TABLE leave_balance (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id   BIGINT       NOT NULL REFERENCES employee (id),
    leave_type_id BIGINT       NOT NULL REFERENCES leave_type (id),
    year          SMALLINT     NOT NULL CHECK (year BETWEEN 2000 AND 2100),
    -- Copied from leave_type.requires_balance when the row is created.
    capped        BOOLEAN      NOT NULL,
    allocated     NUMERIC(6,2) NOT NULL DEFAULT 0 CHECK (allocated >= 0),
    carried       NUMERIC(6,2) NOT NULL DEFAULT 0 CHECK (carried >= 0),
    adjusted      NUMERIC(6,2) NOT NULL DEFAULT 0,
    used          NUMERIC(6,2) NOT NULL DEFAULT 0 CHECK (used >= 0),
    pending       NUMERIC(6,2) NOT NULL DEFAULT 0 CHECK (pending >= 0),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (employee_id, leave_type_id, year),
    CONSTRAINT ck_leave_balance_available
        CHECK (NOT capped OR allocated + carried + adjusted - used - pending >= 0)
);
CREATE INDEX idx_leave_balance_type ON leave_balance (leave_type_id);

CREATE TABLE leave_request (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id       BIGINT        NOT NULL REFERENCES employee (id),
    leave_type_id     BIGINT        NOT NULL REFERENCES leave_type (id),
    start_date        DATE          NOT NULL,
    end_date          DATE          NOT NULL,
    original_end_date DATE          NOT NULL,
    session           VARCHAR(12)   NOT NULL CHECK (session IN ('FULL_DAY', 'FIRST_HALF', 'SECOND_HALF')),
    days              NUMERIC(6,2)  NOT NULL CHECK (days > 0),
    reason            VARCHAR(1000) NOT NULL,
    status            VARCHAR(20)   NOT NULL CHECK (status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED',
                                                               'REJECTED_BY_MANAGER', 'REJECTED_BY_HR', 'CANCELLED')),
    -- Half days occupy half of the date so a morning and an afternoon request on the same day do not overlap.
    period            TSRANGE GENERATED ALWAYS AS (
                          CASE session
                              WHEN 'FIRST_HALF'  THEN tsrange(start_date + TIME '00:00', start_date + TIME '12:00')
                              WHEN 'SECOND_HALF' THEN tsrange(start_date + TIME '12:00', (start_date + 1) + TIME '00:00')
                              ELSE tsrange(start_date + TIME '00:00', (end_date + 1) + TIME '00:00')
                          END) STORED,
    submitted_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    decided_at        TIMESTAMPTZ,
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version           INTEGER       NOT NULL DEFAULT 0,
    CHECK (end_date >= start_date),
    CHECK (original_end_date >= end_date),
    CHECK (session = 'FULL_DAY' OR start_date = end_date),
    CONSTRAINT ex_leave_request_overlap EXCLUDE USING gist (employee_id WITH =, period WITH &&)
        WHERE (status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED'))
);
CREATE INDEX idx_leave_request_employee ON leave_request (employee_id, start_date DESC);
CREATE INDEX idx_leave_request_type ON leave_request (leave_type_id);
CREATE INDEX idx_leave_request_status ON leave_request (status, start_date);
CREATE INDEX idx_leave_request_dates ON leave_request (start_date, end_date);

CREATE TABLE leave_approval (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    request_id  BIGINT        NOT NULL REFERENCES leave_request (id),
    actor_id    BIGINT        REFERENCES app_user (id),
    acting_role VARCHAR(20)   NOT NULL,
    action      VARCHAR(12)   NOT NULL CHECK (action IN ('SUBMIT', 'APPROVE', 'REJECT', 'CANCEL', 'CURTAIL', 'REQUOTE')),
    from_status VARCHAR(20),
    to_status   VARCHAR(20)   NOT NULL,
    remarks     VARCHAR(1000),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_leave_approval_request ON leave_approval (request_id, created_at);
CREATE INDEX idx_leave_approval_actor ON leave_approval (actor_id, created_at DESC);

CREATE TABLE leave_ledger (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    balance_id      BIGINT        NOT NULL REFERENCES leave_balance (id),
    entry_type      VARCHAR(16)   NOT NULL CHECK (entry_type IN ('ALLOCATION', 'ACCRUAL', 'CARRY_FORWARD', 'RESERVE',
                                                                 'RELEASE', 'DEDUCT', 'REVERSAL', 'ADJUSTMENT',
                                                                 'COMP_OFF_CREDIT', 'EXPIRY')),
    -- Positive for every entry except ADJUSTMENT, which carries its own sign.
    amount          NUMERIC(6,2)  NOT NULL CHECK (amount <> 0 AND (entry_type = 'ADJUSTMENT' OR amount > 0)),
    request_id      BIGINT        REFERENCES leave_request (id),
    actor_id        BIGINT        REFERENCES app_user (id),
    note            VARCHAR(300),
    idempotency_key VARCHAR(120)  UNIQUE,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_leave_ledger_balance ON leave_ledger (balance_id, created_at);
CREATE INDEX idx_leave_ledger_request ON leave_ledger (request_id);
CREATE INDEX idx_leave_ledger_actor ON leave_ledger (actor_id);

CREATE TABLE attendance_record (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id     BIGINT       NOT NULL REFERENCES employee (id),
    work_date       DATE         NOT NULL,
    check_in_at     TIMESTAMPTZ  NOT NULL,
    check_out_at    TIMESTAMPTZ,
    worked_minutes  INTEGER      CHECK (worked_minutes >= 0),
    -- Set when the day is closed by a check-out or a correction; open days stay NULL.
    status          VARCHAR(16)  CHECK (status IN ('PRESENT', 'HALF_DAY', 'SHORT_DAY', 'WORKED_HOLIDAY')),
    late            BOOLEAN      NOT NULL DEFAULT FALSE,
    early_departure BOOLEAN      NOT NULL DEFAULT FALSE,
    source          VARCHAR(12)  NOT NULL DEFAULT 'SELF' CHECK (source IN ('SELF', 'CORRECTION', 'HR')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version         INTEGER      NOT NULL DEFAULT 0,
    UNIQUE (employee_id, work_date),
    CHECK (check_out_at IS NULL OR check_out_at > check_in_at)
);
CREATE INDEX idx_attendance_date ON attendance_record (work_date);

CREATE TABLE attendance_correction (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id         BIGINT        NOT NULL REFERENCES employee (id),
    work_date           DATE          NOT NULL,
    requested_check_in  TIMESTAMPTZ   NOT NULL,
    requested_check_out TIMESTAMPTZ   NOT NULL,
    reason              VARCHAR(1000) NOT NULL,
    status              VARCHAR(10)   NOT NULL DEFAULT 'PENDING'
                                      CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    reviewer_id         BIGINT        REFERENCES app_user (id),
    review_remarks      VARCHAR(1000),
    reviewed_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version             INTEGER       NOT NULL DEFAULT 0,
    CHECK (requested_check_out > requested_check_in)
);
CREATE INDEX idx_correction_employee ON attendance_correction (employee_id, work_date DESC);
CREATE INDEX idx_correction_status ON attendance_correction (status, created_at);
CREATE INDEX idx_correction_reviewer ON attendance_correction (reviewer_id);
CREATE UNIQUE INDEX uq_correction_pending ON attendance_correction (employee_id, work_date) WHERE status = 'PENDING';

CREATE TABLE comp_off_request (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id          BIGINT        NOT NULL REFERENCES employee (id),
    attendance_record_id BIGINT        NOT NULL REFERENCES attendance_record (id),
    work_date            DATE          NOT NULL,
    days                 NUMERIC(3,1)  NOT NULL CHECK (days IN (0.5, 1.0)),
    reason               VARCHAR(1000) NOT NULL,
    status               VARCHAR(10)   NOT NULL DEFAULT 'PENDING'
                                       CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    reviewer_id          BIGINT        REFERENCES app_user (id),
    review_remarks       VARCHAR(1000),
    reviewed_at          TIMESTAMPTZ,
    expires_on           DATE,
    expired              BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version              INTEGER       NOT NULL DEFAULT 0
);
CREATE INDEX idx_comp_off_employee ON comp_off_request (employee_id, work_date DESC);
CREATE INDEX idx_comp_off_attendance ON comp_off_request (attendance_record_id);
CREATE INDEX idx_comp_off_status ON comp_off_request (status, expires_on);
CREATE INDEX idx_comp_off_reviewer ON comp_off_request (reviewer_id);
CREATE UNIQUE INDEX uq_comp_off_active ON comp_off_request (employee_id, work_date)
    WHERE status IN ('PENDING', 'APPROVED');

CREATE TABLE notification (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES app_user (id),
    type       VARCHAR(40)  NOT NULL,
    title      VARCHAR(160) NOT NULL,
    body       VARCHAR(600) NOT NULL,
    link       VARCHAR(200),
    dedupe_key VARCHAR(200) NOT NULL UNIQUE,
    read_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_notification_user ON notification (user_id, created_at DESC);
CREATE INDEX idx_notification_unread ON notification (user_id) WHERE read_at IS NULL;

CREATE TABLE audit_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id    BIGINT       REFERENCES app_user (id),
    actor_label VARCHAR(160) NOT NULL,
    action      VARCHAR(40)  NOT NULL,
    category    VARCHAR(20)  NOT NULL CHECK (category IN ('AUTH', 'USER', 'EMPLOYEE', 'ORGANIZATION', 'LEAVE',
                                                          'BALANCE', 'ATTENDANCE', 'POLICY', 'SETTINGS')),
    entity_type VARCHAR(40),
    entity_id   VARCHAR(40),
    summary     VARCHAR(300) NOT NULL,
    before_data JSONB,
    after_data  JSONB,
    ip_address  VARCHAR(64),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_created ON audit_log (created_at DESC);
CREATE INDEX idx_audit_actor ON audit_log (actor_id, created_at DESC);
CREATE INDEX idx_audit_entity ON audit_log (entity_type, entity_id);
CREATE INDEX idx_audit_category ON audit_log (category, created_at DESC);

CREATE TABLE password_reset_token (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES app_user (id),
    token_hash CHAR(64)    NOT NULL UNIQUE,
    issued_by  BIGINT      REFERENCES app_user (id),
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_reset_token_user ON password_reset_token (user_id);
CREATE INDEX idx_reset_token_issuer ON password_reset_token (issued_by);
