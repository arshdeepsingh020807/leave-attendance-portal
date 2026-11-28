package com.leavedesk.common.testsupport;

import java.util.List;

import javax.sql.DataSource;

import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Returns the database to its freshly migrated state: every table emptied, then the reference data from V2
 * re-applied. Only exists for automated tests and the e2e profile.
 */
@Component
@Profile("test | e2e")
public class DatabaseResetter {

    private final JdbcClient jdbc;
    private final DataSource dataSource;

    public DatabaseResetter(JdbcClient jdbc, DataSource dataSource) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
    }

    @Transactional
    public void reset() {
        List<String> tables = jdbc.sql("""
                        SELECT quote_ident(tablename) FROM pg_tables
                        WHERE schemaname = current_schema() AND tablename <> 'flyway_schema_history'""")
                .query(String.class).list();
        jdbc.sql("TRUNCATE " + String.join(", ", tables) + " RESTART IDENTITY CASCADE").update();
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V2__reference_data.sql"))
                .execute(dataSource);
    }
}
