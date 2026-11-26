package one.eone.app.domain.user;

import java.time.Duration;
import java.time.Instant;
import one.eone.app.global.error.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserTest {

    @Test
    @DisplayName("신규 사용자 생성 시 이메일은 소문자·공백 제거로 정규화되고 ACTIVE 상태가 된다")
    void normalizesEmailAndInitializesActiveStatus() {
        User user = User.create("  Alice.Dev@Eone.One ", "hashed-pw", " Alice ");

        assertThat(user.getEmail()).isEqualTo("alice.dev@eone.one");
        assertThat(user.getName()).isEqualTo("Alice");
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getFailedLoginAttempts()).isZero();
    }

    @Test
    @DisplayName("연속 로그인 실패가 임계치에 도달하면 지정된 시간 동안 LOCKED 상태로 전환된다")
    void locksTemporarilyAfterMaxFailedAttempts() {
        User user = User.create("user@eone.one", "hashed-pw", "User");
        Instant now = Instant.parse("2026-11-27T00:00:00Z");

        for (int i = 0; i < 4; i++) {
            boolean locked = user.recordLoginFailure(5, Duration.ofMinutes(15), now);
            assertThat(locked).isFalse();
            assertThat(user.isCurrentlyLocked(now)).isFalse();
        }

        boolean lockedOnFifth = user.recordLoginFailure(5, Duration.ofMinutes(15), now);
        assertThat(lockedOnFifth).isTrue();
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.isCurrentlyLocked(now.plusSeconds(60))).isTrue();
        assertThat(user.isCurrentlyLocked(now.plus(Duration.ofMinutes(16)))).isFalse();
    }

    @Test
    @DisplayName("탈퇴(withdraw)한 계정은 중복 탈퇴나 프로필 변경 시 USER_ALREADY_WITHDRAWN 예외를 던진다")
    void preventsMutationAfterWithdrawal() {
        User user = User.create("bye@eone.one", "hashed-pw", "Bye");
        Instant withdrawnAt = Instant.parse("2026-11-27T01:00:00Z");

        user.withdraw(withdrawnAt);

        assertThat(user.getStatus()).isEqualTo(UserStatus.WITHDRAWN);
        assertThat(user.getDeletedAt()).isEqualTo(withdrawnAt);

        assertThatThrownBy(() -> user.changeName("NewName"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(UserErrorCode.USER_ALREADY_WITHDRAWN);

        assertThatThrownBy(() -> user.withdraw(withdrawnAt.plusSeconds(10)))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(UserErrorCode.USER_ALREADY_WITHDRAWN);
    }
}
