package com.leavedesk.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

class DatabaseUrlEnvironmentPostProcessorTest {

    @Test
    @Tag("REQ-DEP-02")
    void convertsRenderStyleUrlWithCredentialsAndQuery() {
        Map<String, Object> props = DatabaseUrlEnvironmentPostProcessor.toJdbcProperties(
                "postgresql://app:p%40ss+w0rd@dpg-abc.singapore-postgres.render.com:5432/app_db?sslmode=require");
        assertThat(props).containsEntry("JDBC_DATABASE_URL",
                        "jdbc:postgresql://dpg-abc.singapore-postgres.render.com:5432/app_db?sslmode=require")
                .containsEntry("JDBC_DATABASE_USERNAME", "app")
                .containsEntry("JDBC_DATABASE_PASSWORD", "p@ss+w0rd");
    }

    @Test
    void acceptsPostgresSchemeAndMissingPort() {
        assertThat(DatabaseUrlEnvironmentPostProcessor.toJdbcProperties("postgres://u:p@internal-host/db"))
                .containsEntry("JDBC_DATABASE_URL", "jdbc:postgresql://internal-host/db");
    }

    @Test
    void handlesOneCharacterDatabaseNamesAndUsersWithoutPasswords() {
        assertThat(DatabaseUrlEnvironmentPostProcessor.toJdbcProperties("postgresql://solo@h:1/d"))
                .containsEntry("JDBC_DATABASE_URL", "jdbc:postgresql://h:1/d")
                .containsEntry("JDBC_DATABASE_USERNAME", "solo")
                .containsEntry("JDBC_DATABASE_PASSWORD", "");
        assertThat(DatabaseUrlEnvironmentPostProcessor.toJdbcProperties("postgresql://h/db"))
                .containsOnlyKeys("JDBC_DATABASE_URL");
    }

    @Test
    void rejectsOtherSchemesAndMissingDatabase() {
        assertThatThrownBy(() -> DatabaseUrlEnvironmentPostProcessor.toJdbcProperties("mysql://u:p@h/db"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DatabaseUrlEnvironmentPostProcessor.toJdbcProperties("postgresql://u:p@h/"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void explicitJdbcSettingsWin() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("DATABASE_URL", "postgresql://u:p@h/db")
                .withProperty("JDBC_DATABASE_URL", "jdbc:postgresql://explicit/db");
        new DatabaseUrlEnvironmentPostProcessor().postProcessEnvironment(environment, new SpringApplication());
        assertThat(environment.getProperty("JDBC_DATABASE_URL")).isEqualTo("jdbc:postgresql://explicit/db");
        assertThat(environment.getProperty("JDBC_DATABASE_USERNAME")).isNull();
    }

    @Test
    @Tag("REQ-DEP-02")
    void populatesJdbcSettingsFromDatabaseUrl() {
        MockEnvironment environment = new MockEnvironment().withProperty("DATABASE_URL", "postgresql://u:p@h:5432/db");
        new DatabaseUrlEnvironmentPostProcessor().postProcessEnvironment(environment, new SpringApplication());
        assertThat(environment.getProperty("JDBC_DATABASE_URL")).isEqualTo("jdbc:postgresql://h:5432/db");
        assertThat(environment.getProperty("JDBC_DATABASE_USERNAME")).isEqualTo("u");
        assertThat(environment.getProperty("JDBC_DATABASE_PASSWORD")).isEqualTo("p");
    }
}
