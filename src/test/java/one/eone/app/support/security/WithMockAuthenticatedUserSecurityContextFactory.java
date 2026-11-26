package one.eone.app.support.security;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import one.eone.app.global.security.AuthenticatedUser;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

public class WithMockAuthenticatedUserSecurityContextFactory
        implements WithSecurityContextFactory<WithMockAuthenticatedUser> {

    @Override
    public SecurityContext createSecurityContext(WithMockAuthenticatedUser annotation) {
        Set<String> authoritySet = Set.copyOf(Arrays.asList(annotation.authorities()));
        AuthenticatedUser principal = new AuthenticatedUser(
                annotation.userId(),
                annotation.email(),
                authoritySet
        );
        List<SimpleGrantedAuthority> grantedAuthorities = authoritySet.stream()
                .map(SimpleGrantedAuthority::new)
                .toList();

        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, grantedAuthorities);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        return context;
    }
}
