package one.eone.app.domain.auth;

import org.jspecify.annotations.Nullable;

public record ClientRequestMetadata(
        @Nullable String clientIp,
        @Nullable String userAgent
) {

    public static ClientRequestMetadata empty() {
        return new ClientRequestMetadata(null, null);
    }
}
