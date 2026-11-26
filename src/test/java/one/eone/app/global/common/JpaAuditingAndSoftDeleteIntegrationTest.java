package one.eone.app.global.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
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
                    AuditedRoleProbe probe = new AuditedRoleProbe("ROLE_AUDIT_TEST_1", "초기 이름");
                    entityManager.persist(probe);
                    entityManager.flush();
                    return probe.getId();
                })
        );

        SecurityAuditorAware.runWithAuditor(202L, () ->
                transactionTemplate.executeWithoutResult(status -> {
                    AuditedRoleProbe found = entityManager.find(AuditedRoleProbe.class, savedId);
                    assertThat(found).isNotNull();
                    found.rename("변경된 이름");
                    entityManager.flush();
                })
        );

        transactionTemplate.executeWithoutResult(status -> {
            AuditedRoleProbe verified = entityManager.find(AuditedRoleProbe.class, savedId);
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
        // 1. 첫 가입 성공
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, name, status) VALUES (?, ?, ?, ?)",
                "rejoin@eone.one", "hashed-pw-1", "User1", "ACTIVE"
        );

        // 2. 활성 상태(deleted_at IS NULL)에서 동일 이메일 INSERT 시 유니크 제약 위반 발생
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, name, status) VALUES (?, ?, ?, ?)",
                "rejoin@eone.one", "hashed-pw-2", "User2", "ACTIVE"
        )).isInstanceOf(DataIntegrityViolationException.class);

        // 3. 첫 계정 소프트 삭제(탈퇴)
        jdbcTemplate.update(
                "UPDATE users SET status = 'WITHDRAWN', deleted_at = CURRENT_TIMESTAMP WHERE email = ? AND deleted_at IS NULL",
                "rejoin@eone.one"
        );

        // 4. 탈퇴 후 동일 이메일 재가입 성공
        int inserted = jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, name, status) VALUES (?, ?, ?, ?)",
                "rejoin@eone.one", "hashed-pw-3", "User3", "ACTIVE"
        );
        assertThat(inserted).isEqualTo(1);

        // 5. 두 번째 계정까지 탈퇴하더라도 다중 소프트 삭제 이력이 충돌 없이 공존
        int secondWithdraw = jdbcTemplate.update(
                "UPDATE users SET status = 'WITHDRAWN', deleted_at = CURRENT_TIMESTAMP WHERE email = ? AND deleted_at IS NULL",
                "rejoin@eone.one"
        );
        assertThat(secondWithdraw).isEqualTo(1);
    }

    @Entity(name = "AuditedRoleProbe")
    @Table(name = "roles")
    static class AuditedRoleProbe extends BaseEntity {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        @SuppressWarnings("NullAway.Init")
        private Long id;

        @Column(name = "code", nullable = false, unique = true, length = 50)
        private String code;

        @Column(name = "name", nullable = false, length = 100)
        private String name;

        protected AuditedRoleProbe() {
        }

        AuditedRoleProbe(String code, String name) {
            this.code = code;
            this.name = name;
        }

        void rename(String newName) {
            this.name = newName;
        }

        Long getId() {
            return id;
        }
    }
}
