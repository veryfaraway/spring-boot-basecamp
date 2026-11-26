package one.eone.app.global.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenProviderTest {

    private static final String VALID_SECRET = "unit-test-hmac-sha256-secret-key-at-least-32-bytes";

    @Test
    @DisplayName("32바이트 미만의 짧은 JWT 시크릿으로 생성 시 즉시 예외가 발생한다")
    void rejectsShortSecretKey() {
        assertThatThrownBy(() -> new JwtProperties(
                "spring-boot-basecamp",
                "too-short-secret",
                Duration.ofMinutes(30),
                Duration.ofDays(14),
                "refresh_token",
                false
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("NimbusJwtEncoder로 서명한 Access Token을 디코딩하면 사용자 ID와 이메일 클레임이 일치한다")
    void encodesAndDecodesAccessToken() {
        Instant fixedNow = Instant.parse("2026-11-27T00:00:00Z");
        JwtTokenProvider provider = new JwtTokenProvider(defaultProps(), Clock.fixed(fixedNow, ZoneOffset.UTC));

        String token = provider.createAccessToken(42L, "dev@eone.one");
        Jwt decoded = provider.decodeAndValidate(token);

        assertThat(decoded.getSubject()).isEqualTo("42");
        assertThat(decoded.getClaimAsString("email")).isEqualTo("dev@eone.one");
        assertThat(decoded.getClaimAsString("type")).isEqualTo("access");
        assertThat(decoded.getExpiresAt()).isEqualTo(fixedNow.plus(Duration.ofMinutes(30)));
    }

    @Test
    @DisplayName("만료 시각이 지난 토큰이나 서명 키가 다른 위변조 토큰은 JwtException을 발생시킨다")
    void rejectsExpiredOrTamperedToken() {
        Instant issuedAt = Instant.parse("2026-11-27T00:00:00Z");
        JwtTokenProvider issuerProvider = new JwtTokenProvider(defaultProps(), Clock.fixed(issuedAt, ZoneOffset.UTC));
        String token = issuerProvider.createAccessToken(1L, "user@eone.one");

        // 1. 만료 시점 이후 검증기
        JwtTokenProvider futureValidator = new JwtTokenProvider(
                defaultProps(),
                Clock.fixed(issuedAt.plus(Duration.ofMinutes(31)), ZoneOffset.UTC)
        );
        assertThatThrownBy(() -> futureValidator.decodeAndValidate(token))
                .isInstanceOf(JwtException.class);

        // 2. 다른 시크릿 키를 사용하는 검증기 (서명 위변조 시나리오)
        JwtProperties differentKeyProps = new JwtProperties(
                "spring-boot-basecamp",
                "another-different-32-byte-secret-key-for-tamper-check!",
                Duration.ofMinutes(30),
                Duration.ofDays(14),
                "refresh_token",
                false
        );
        JwtTokenProvider otherKeyValidator = new JwtTokenProvider(
                differentKeyProps,
                Clock.fixed(issuedAt, ZoneOffset.UTC)
        );
        assertThatThrownBy(() -> otherKeyValidator.decodeAndValidate(token))
                .isInstanceOf(JwtException.class);
    }

    private JwtProperties defaultProps() {
        return new JwtProperties(
                "spring-boot-basecamp",
                VALID_SECRET,
                Duration.ofMinutes(30),
                Duration.ofDays(14),
                "refresh_token",
                false
        );
    }
}
