package com.leavedesk.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.leavedesk.common.security.Permission;
import com.leavedesk.support.IntegrationTest;

/** Migrations applied to an empty PostgreSQL 18 database, checked against the schema conventions. */
class SchemaIT extends IntegrationTest {

    @Test
    void allMigrationsApplySuccessfullyOnAnEmptyDatabase() {
        List<Boolean> results = jdbc.sql("SELECT success FROM flyway_schema_history WHERE version IS NOT NULL")
                .query(Boolean.class).list();
        assertThat(results).isNotEmpty().containsOnly(true);
        assertThat(jdbc.sql("SELECT extname FROM pg_extension").query(String.class).list())
                .contains("citext", "btree_gist");
    }

    @Test
    void noColumnUsesFloatingPointTypes() {
        List<String> floating = jdbc.sql("""
                        SELECT table_name || '.' || column_name FROM information_schema.columns
                        WHERE table_schema = current_schema() AND data_type IN ('real', 'double precision')""")
                .query(String.class).list();
        assertThat(floating).isEmpty();
    }

    @Test
    void everyForeignKeyIsCoveredByAnIndex() {
        // A foreign key is covered when some index starts with exactly the key's columns.
        List<String> uncovered = jdbc.sql("""
                        SELECT c.conrelid::regclass || '(' || c.conname || ')' FROM pg_constraint c
                        WHERE c.contype = 'f' AND c.connamespace = current_schema()::regnamespace
                          AND NOT EXISTS (
                              SELECT 1 FROM pg_index i
                              WHERE i.indrelid = c.conrelid
                                AND (i.indkey::int2[])[0:array_length(c.conkey, 1) - 1] = c.conkey)""")
                .query(String.class).list();
        assertThat(uncovered).isEmpty();
    }

    @Test
    void permissionEnumMatchesTheSeededPermissions() {
        List<String> seeded = jdbc.sql("SELECT code FROM permission ORDER BY code").query(String.class).list();
        assertThat(seeded).containsExactlyInAnyOrderElementsOf(
                Arrays.stream(Permission.values()).map(Enum::name).toList());
    }

    @Test
    void referenceDataIsSeeded() {
        assertThat(jdbc.sql("SELECT code FROM role ORDER BY rank").query(String.class).list())
                .containsExactly("EMPLOYEE", "MANAGER", "HR", "ADMIN");
        assertThat(jdbc.sql("SELECT code FROM leave_type ORDER BY sort_order").query(String.class).list())
                .containsExactly("CL", "SL", "EL", "CO", "UL");
        assertThat(jdbc.sql("SELECT count(*) FROM leave_policy_rule").query(Integer.class).single()).isEqualTo(5);
        assertThat(jdbc.sql("SELECT timezone FROM org_setting").query(String.class).single()).isEqualTo("Asia/Kolkata");
    }
}
