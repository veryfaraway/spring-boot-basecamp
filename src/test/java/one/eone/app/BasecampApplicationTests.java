package one.eone.app;

import one.eone.app.support.TestcontainersConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class BasecampApplicationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("애플리케이션 컨텍스트가 로드되고 Flyway V1 코어 스키마가 적용된다")
    void contextLoadsAndAppliesFlywaySchema() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name IN ('users', 'roles', 'permissions', 'user_roles', 'role_permissions', 'refresh_tokens', 'audit_logs')
                """,
                Integer.class
        );
        assertThat(tableCount).isEqualTo(7);
    }
}
