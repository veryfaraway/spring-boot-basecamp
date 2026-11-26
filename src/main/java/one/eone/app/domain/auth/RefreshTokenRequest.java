package one.eone.app.domain.auth;

import org.jspecify.annotations.Nullable;

public record RefreshTokenRequest(
        @Nullable String refreshToken
) {
}
