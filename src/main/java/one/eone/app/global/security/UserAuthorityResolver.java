package one.eone.app.global.security;

import java.util.Set;

@FunctionalInterface
public interface UserAuthorityResolver {

    Set<String> resolveAuthorities(Long userId);
}
