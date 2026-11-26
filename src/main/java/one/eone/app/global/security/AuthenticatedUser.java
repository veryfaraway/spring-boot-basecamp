package one.eone.app.global.security;

import java.util.Set;

public record AuthenticatedUser(
        Long userId,
        String email,
        Set<String> authorities
) {

    public AuthenticatedUser {
        authorities = Set.copyOf(authorities);
    }
}
