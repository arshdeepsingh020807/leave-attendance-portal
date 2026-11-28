package com.leavedesk.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.leavedesk.auth.Sessions;
import com.leavedesk.support.IntegrationTest;
import com.leavedesk.user.Role;

@Tag("REQ-RBAC-01")
class BootstrapAdminIT extends IntegrationTest {

    private static final String PASSWORD = "First-Admin-Pass-1";

    @Autowired
    private BootstrapAdmin bootstrap;

    private int count(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }

    @Test
    void aFreshInstallationGetsAnAdministratorWhoCanSignIn() throws Exception {
        assertThat(bootstrap.ensureAdmin(" Owner@Example.com ", PASSWORD)).isTrue();

        assertThat(jdbc.sql("""
                        SELECT string_agg(r.role_code, ',' ORDER BY r.role_code) FROM user_role r
                        JOIN app_user u ON u.id = r.user_id WHERE u.email = 'owner@example.com'""")
                .query(String.class).single()).isEqualTo("ADMIN,EMPLOYEE");
        assertThat(jdbc.sql("""
                        SELECT d.code || ' ' || e.employee_code FROM employee e
                        JOIN department d ON d.id = e.department_id""").query(String.class).single())
                .isEqualTo("ADMIN ADMIN-0001");
        assertThat(Sessions.canSignIn(mvc, "owner@example.com", PASSWORD)).isTrue();
        assertThat(jdbc.sql("SELECT actor_label || ' ' || summary FROM audit_log WHERE action = 'BOOTSTRAP_ADMIN_CREATED'")
                .query(String.class).single()).isEqualTo("system Created the first administrator account "
                        + "owner@example.com").doesNotContain(PASSWORD);
    }

    @Test
    void itIsIdempotentAndReusesAnExistingAdministrationDepartment() {
        data.department("ADMIN", "Administration");
        assertThat(bootstrap.ensureAdmin("owner@example.com", PASSWORD)).isTrue();
        assertThat(bootstrap.ensureAdmin("other@example.com", PASSWORD)).isFalse();
        assertThat(count("SELECT count(*) FROM department")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM app_user")).isEqualTo(1);
    }

    @Test
    void nothingHappensWhileAnActiveAdministratorExists() {
        data.employee(data.department("ENG", "Engineering"), null, Role.ADMIN);
        assertThat(bootstrap.ensureAdmin("owner@example.com", PASSWORD)).isFalse();
        assertThat(count("SELECT count(*) FROM app_user")).isEqualTo(1);
    }

    @Test
    @Tag("REQ-AUTH-02")
    void aWeakPasswordStopsStartupWithoutRevealingIt() {
        assertThatThrownBy(() -> bootstrap.ensureAdmin("owner@example.com", "password"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("BOOTSTRAP_ADMIN_PASSWORD breaks the password policy: Use at least 12 characters.");
        assertThat(count("SELECT count(*) FROM app_user")).isZero();
    }

    @Test
    void anExistingNonAdministratorAccountIsNotTakenOver() {
        var person = data.employee(data.department("ENG", "Engineering"), null);
        assertThatThrownBy(() -> bootstrap.ensureAdmin(person.email(), PASSWORD))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("BOOTSTRAP_ADMIN_EMAIL belongs to an existing account");
    }

    @Test
    void theStartupListenerSkipsWhenNotConfigured() {
        bootstrap.onReady();
        assertThat(count("SELECT count(*) FROM app_user")).isZero();
    }
}
