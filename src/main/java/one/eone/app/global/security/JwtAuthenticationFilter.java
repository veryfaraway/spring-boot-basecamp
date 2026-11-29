package one.eone.app.global.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenProvider jwtTokenProvider;
    private final ObjectProvider<UserAuthorityResolver> authorityResolverProvider;

    public JwtAuthenticationFilter(
            JwtTokenProvider jwtTokenProvider,
            ObjectProvider<UserAuthorityResolver> authorityResolverProvider
    ) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.authorityResolverProvider = authorityResolverProvider;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String token = extractBearerToken(request);
        if (token != null) {
            authenticateRequest(request, token);
        }
        filterChain.doFilter(request, response);
    }

    private void authenticateRequest(HttpServletRequest request, String token) {
        try {
            Jwt jwt = jwtTokenProvider.decodeAndValidate(token);
            if (!"access".equals(jwt.getClaimAsString("type"))) {
                request.setAttribute(CustomAuthenticationEntryPoint.AUTH_ERROR_ATTRIBUTE, SecurityErrorCode.INVALID_TOKEN);
                return;
            }

            Long userId = Long.parseLong(jwt.getSubject());
            String email = jwt.getClaimAsString("email");
            if (email == null) {
                request.setAttribute(CustomAuthenticationEntryPoint.AUTH_ERROR_ATTRIBUTE, SecurityErrorCode.INVALID_TOKEN);
                return;
            }

            UserAuthorityResolver resolver = authorityResolverProvider.getIfAvailable();
            Optional<Set<String>> resolved = resolver != null
                    ? resolver.resolveAuthorities(userId)
                    : Optional.of(Set.of());
            if (resolved.isEmpty()) {
                // 서명·만료는 유효하지만 주체가 탈퇴/삭제되어 더 이상 활성 사용자가 아닌 경우
                log.debug("Rejected access token of inactive principal: userId={}", userId);
                request.setAttribute(CustomAuthenticationEntryPoint.AUTH_ERROR_ATTRIBUTE, SecurityErrorCode.INVALID_TOKEN);
                return;
            }
            Set<String> authorities = resolved.get();

            AuthenticatedUser principal = new AuthenticatedUser(userId, email, authorities);
            List<SimpleGrantedAuthority> grantedAuthorities = authorities.stream()
                    .map(SimpleGrantedAuthority::new)
                    .toList();

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, null, grantedAuthorities);
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (JwtValidationException ex) {
            boolean expired = ex.getErrors().stream()
                    .anyMatch(err -> err.getDescription() != null && err.getDescription().contains("expired"));
            request.setAttribute(
                    CustomAuthenticationEntryPoint.AUTH_ERROR_ATTRIBUTE,
                    expired ? SecurityErrorCode.EXPIRED_TOKEN : SecurityErrorCode.INVALID_TOKEN
            );
            SecurityContextHolder.clearContext();
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Invalid JWT token rejected: {}", ex.getMessage());
            request.setAttribute(CustomAuthenticationEntryPoint.AUTH_ERROR_ATTRIBUTE, SecurityErrorCode.INVALID_TOKEN);
            SecurityContextHolder.clearContext();
        }
    }

    private @Nullable String extractBearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(header) && header.startsWith(BEARER_PREFIX)) {
            String token = header.substring(BEARER_PREFIX.length()).trim();
            return token.isEmpty() ? null : token;
        }
        return null;
    }
}
