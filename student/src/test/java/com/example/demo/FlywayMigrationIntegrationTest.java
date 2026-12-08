package com.example.demo;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.datasource.url=jdbc:h2:mem:flywaydb;MODE=MySQL;NON_KEYWORDS=YEAR;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.flyway.url=jdbc:h2:mem:flywaydb;MODE=MySQL;NON_KEYWORDS=YEAR;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.flyway.user=sa",
        "spring.flyway.password="
})
@ActiveProfiles("test")
class FlywayMigrationIntegrationTest {

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void appliesAllVersionedMigrationsToAnEmptyDatabase() {
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("4");

        assertTableExists("student");
        assertTableExists("app_users");
        assertTableExists("student_audit_events");
        assertTableExists("email_verification_tokens");
        assertTableExists("password_reset_tokens");
        assertTableExists("refresh_tokens");

        Integer emailVerifiedColumnCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE TABLE_NAME = 'APP_USERS' AND COLUMN_NAME = 'EMAIL_VERIFIED'",
                Integer.class);
        assertThat(emailVerifiedColumnCount).isEqualTo(1);
    }

    private void assertTableExists(String tableName) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = ?",
                Integer.class,
                tableName.toUpperCase());
        assertThat(count).as("table %s should be created by Flyway", tableName).isEqualTo(1);
    }
}
