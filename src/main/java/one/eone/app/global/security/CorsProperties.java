package one.eone.app.global.security;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 브라우저 SPA용 CORS 허용 Origin 목록.
 *
 * <p>Refresh Token을 HttpOnly 쿠키로 주고받기 때문에 {@code allowCredentials=true}가 필수이고,
 * 이 경우 와일드카드 {@code *}는 스펙상 금지된다. 실수로 넣으면 기동 시점에 실패시킨다.
 */
@ConfigurationProperties(prefix = "app.security.cors")
public record CorsProperties(
        @DefaultValue List<String> allowedOrigins
) {

    public CorsProperties {
        allowedOrigins = allowedOrigins.stream()
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
        if (allowedOrigins.contains("*")) {
            throw new IllegalArgumentException(
                    "app.security.cors.allowed-origins must not contain '*' when credentials (refresh cookie) are allowed.");
        }
    }
}
