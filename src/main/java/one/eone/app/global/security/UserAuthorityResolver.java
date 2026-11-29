package one.eone.app.global.security;

import java.util.Optional;
import java.util.Set;

/**
 * Port that lets the global security layer resolve the current authorities of a JWT subject
 * without depending on any business domain.
 *
 * <p>Implementations must return {@link Optional#empty()} when the subject is no longer an active
 * principal (e.g. withdrawn or deleted). The {@link JwtAuthenticationFilter} then rejects the
 * still-unexpired access token with {@code 401 INVALID_TOKEN} instead of authenticating it.
 */
@FunctionalInterface
public interface UserAuthorityResolver {

    Optional<Set<String>> resolveAuthorities(Long userId);
}
