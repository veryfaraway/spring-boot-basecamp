package one.eone.app.global.common;

import jakarta.persistence.EntityManager;
import one.eone.app.domain.role.Role;
import one.eone.app.global.audit.SecurityAuditorAware;
import one.eone.app.support.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class JpaAuditingAndSoftDeleteIntegrationTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void tearDown() {
        jdbcTemplate.execute("DELETE FROM roles WHERE code LIKE 'ROLE_AUDIT_TEST_%'");
        jdbcTemplate.execute("DELETE FROM users WHERE email = 'rejoin@eone.one'");
    }

    @Test
    @DisplayName("BaseEntity 상속 엔티티는 생성·수정 시각과 인증 주체 ID(createdBy/updatedBy)를 자동 기록한다")
    void populatesAuditingFieldsAutomatically() {
        Long savedId = SecurityAuditorAware.callWithAuditor(101L, () ->
                transactionTemplate.execute(status -> {
                    Role probe = Role.create("ROLE_AUDIT_TEST_1", "초기 이름", "설명");
                    entityManager.persist(probe);
                    entityManager.flush();
                    return probe.getId();
                })
        );

        SecurityAuditorAware.runWithAuditor(202L, () ->
                transactionTemplate.executeWithoutResult(status -> {
                    Role found = entityManager.find(Role.class, savedId);
                    assertThat(found).isNotNull();
                    found.rename("변경된 이름");
                    entityManager.flush();
                })
        );

        transactionTemplate.executeWithoutResult(status -> {
            Role verified = entityManager.find(Role.class, savedId);
            assertThat(verified).isNotNull();
            assertThat(verified.getCreatedAt()).isNotNull();
            assertThat(verified.getUpdatedAt()).isAfterOrEqualTo(verified.getCreatedAt());
            assertThat(verified.getCreatedBy()).isEqualTo(101L);
            assertThat(verified.getUpdatedBy()).isEqualTo(202L);
        });
    }

    @Test
    @DisplayName("PostgreSQL Partial Unique Index로 활성 이메일 중복은 차단하고 소프트 삭제 후 재가입은 허용한다")
    void enforcesPartialUniqueIndexForSoftDeletedUsers() {
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, name, status) VALUES (?, ?, ?, ?)",
                "rejoin@eone.one", "hashed-pw-1", "User1", "ACTIVE"
        );

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, name, status) VALUES (?, ?, ?, ?)",
                "rejoin@eone.one", "hashed-pw-2", "User2", "ACTIVE"
        )).isInstanceOf(DataIntegrityViolationException.class);

        jdbcTemplate.update(
                "UPDATE users SET status = 'WITHDRAWN', deleted_at = CURRENT_TIMESTAMP WHERE email = ? AND deleted_at IS NULL",
                "rejoin@eone.one"
        );

        int inserted = jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, name, status) VALUES (?, ?, ?, ?)",
                "rejoin@eone.one", "hashed-pw-3", "User3", "ACTIVE"
        );
        assertThat(inserted).isEqualTo(1);

        int secondWithdraw = jdbcTemplate.update(
                "UPDATE users SET status = 'WITHDRAWN', deleted_at = CURRENT_TIMESTAMP WHERE email = ? AND deleted_at IS NULL",
                "rejoin@eone.one"
        );
        assertThat(secondWithdraw).isEqualTo(1);
    }
}
