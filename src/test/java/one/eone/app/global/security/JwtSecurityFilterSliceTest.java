package one.eone.app.global.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import one.eone.app.global.common.ApiResponse;
import one.eone.app.global.config.JacksonConfig;
import one.eone.app.global.config.SecurityConfig;
import one.eone.app.global.error.GlobalExceptionHandler;
import one.eone.app.global.filter.MdcTraceFilter;
import one.eone.app.support.security.WithMockAuthenticatedUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = JwtSecurityFilterSliceTest.SecurityProbeController.class)
@ActiveProfiles("test")
@Import({
        JacksonConfig.class,
        MdcTraceFilter.class,
        GlobalExceptionHandler.class,
        SecurityConfig.class,
        JwtTokenProvider.class,
        CustomAuthenticationEntryPoint.class,
        CustomAccessDeniedHandler.class,
        JwtSecurityFilterSliceTest.SecurityProbeController.class
})
class JwtSecurityFilterSliceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private JwtProperties jwtProperties;

    @Test
    @DisplayName("토큰 없이 보호된 API 호출 시 필터 단에서 401 AUTH_003 ApiResponse JSON을 반환한다")
    void returns401UnauthorizedWhenTokenMissing() throws Exception {
        mockMvc.perform(get("/test/security/protected"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(SecurityErrorCode.UNAUTHORIZED.getCode()))
                .andExpect(jsonPath("$.traceId", not(emptyOrNullString())));
    }

    @Test
    @DisplayName("위변조된 Bearer 토큰으로 호출 시 401 AUTH_004 ApiResponse JSON을 반환한다")
    void returns401InvalidTokenWhenTampered() throws Exception {
        mockMvc.perform(get("/test/security/protected")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.tampered.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(SecurityErrorCode.INVALID_TOKEN.getCode()))
                .andExpect(jsonPath("$.traceId", not(emptyOrNullString())));
    }

    @Test
    @DisplayName("만료된 Access Token으로 보호된 API 호출 시 401 AUTH_005(EXPIRED_TOKEN)를 구분해 반환한다")
    void returns401ExpiredTokenWhenAccessTokenExpired() throws Exception {
        JwtTokenProvider pastIssuer = new JwtTokenProvider(
                jwtProperties,
                Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC)
        );
        String expiredToken = pastIssuer.createAccessToken(7L, "expired@eone.one");

        mockMvc.perform(get("/test/security/protected")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(SecurityErrorCode.EXPIRED_TOKEN.getCode()))
                .andExpect(jsonPath("$.traceId", not(emptyOrNullString())));
    }

    @Test
    @DisplayName("만료된 Access Token 헤더가 붙어 있어도 permitAll 엔드포인트(/api/v1/auth/refresh)는 차단하지 않고 통과시킨다")
    void allowsPermitAllEndpointEvenWithExpiredBearerHeader() throws Exception {
        JwtTokenProvider pastIssuer = new JwtTokenProvider(
                jwtProperties,
                Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC)
        );
        String expiredToken = pastIssuer.createAccessToken(7L, "expired@eone.one");

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("refresh-reachable"));
    }

    @Test
    @DisplayName("유효한 Access Token으로 호출 시 SecurityContext에 AuthenticatedUser가 주입된다")
    void authenticatesValidBearerToken() throws Exception {
        String validToken = jwtTokenProvider.createAccessToken(99L, "valid@eone.one");

        mockMvc.perform(get("/test/security/protected")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("99:valid@eone.one"));
    }

    @Test
    @WithMockAuthenticatedUser(userId = 10L, authorities = {"USER_READ"})
    @DisplayName("권한이 부족한 인증 사용자가 @PreAuthorize 보호 API 호출 시 500이 아닌 403 AUTH_007 ApiResponse를 반환한다")
    void returns403AccessDeniedWhenInsufficientAuthority() throws Exception {
        mockMvc.perform(get("/test/security/admin-only"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(SecurityErrorCode.ACCESS_DENIED.getCode()))
                .andExpect(jsonPath("$.traceId", not(emptyOrNullString())));
    }

    @Test
    @WithMockAuthenticatedUser(userId = 1L, authorities = {"ROLE_MANAGE"})
    @DisplayName("필요 권한(ROLE_MANAGE)을 보유한 사용자는 @PreAuthorize 보호 API에 정상 접근한다")
    void allowsAccessWhenRequiredAuthorityPresent() throws Exception {
        mockMvc.perform(get("/test/security/admin-only"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("admin-ok"));
    }

    @RestController
    static class SecurityProbeController {

        @GetMapping("/test/security/protected")
        ApiResponse<String> protectedEndpoint(@AuthenticationPrincipal AuthenticatedUser user) {
            return ApiResponse.ok(user.userId() + ":" + user.email());
        }

        @PreAuthorize("hasAuthority('ROLE_MANAGE')")
        @GetMapping("/test/security/admin-only")
        ApiResponse<String> adminOnlyEndpoint() {
            return ApiResponse.ok("admin-ok");
        }

        @PostMapping("/api/v1/auth/refresh")
        ApiResponse<String> publicRefreshProbe() {
            return ApiResponse.ok("refresh-reachable");
        }
    }
}
