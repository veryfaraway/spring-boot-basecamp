package one.eone.app.domain.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import one.eone.app.domain.user.SignupRequest;
import one.eone.app.domain.user.SignupResponse;
import one.eone.app.domain.user.UserService;
import one.eone.app.global.common.ApiResponse;
import one.eone.app.global.security.AuthenticatedUser;
import one.eone.app.global.security.JwtProperties;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "회원가입, JWT 로그인, 토큰 갱신 및 로그아웃 API")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final UserService userService;
    private final AuthService authService;
    private final JwtProperties jwtProperties;

    public AuthController(
            UserService userService,
            AuthService authService,
            JwtProperties jwtProperties
    ) {
        this.userService = userService;
        this.authService = authService;
        this.jwtProperties = jwtProperties;
    }

    @Operation(summary = "신규 회원가입")
    @PostMapping("/signup")
    public ResponseEntity<ApiResponse<SignupResponse>> signup(@Valid @RequestBody SignupRequest request) {
        SignupResponse response = userService.signup(request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.ok(response));
    }

    @Operation(summary = "이메일·비밀번호 로그인")
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<TokenResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest
    ) {
        TokenResponse tokenResponse = authService.login(request, extractMetadata(servletRequest));
        ResponseCookie refreshCookie = buildRefreshCookie(
                tokenResponse.refreshToken(),
                jwtProperties.refreshExpiration().toSeconds()
        );
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
                .body(ApiResponse.ok(tokenResponse));
    }

    @Operation(summary = "Refresh Token 회전 갱신 (RTR & 재사용 탐지)")
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<TokenResponse>> refresh(
            @RequestBody(required = false) @Nullable RefreshTokenRequest bodyRequest,
            HttpServletRequest servletRequest
    ) {
        String rawRefreshToken = resolveRefreshToken(bodyRequest, servletRequest);
        TokenResponse rotated = authService.refresh(rawRefreshToken, extractMetadata(servletRequest));
        ResponseCookie refreshCookie = buildRefreshCookie(
                rotated.refreshToken(),
                jwtProperties.refreshExpiration().toSeconds()
        );
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
                .body(ApiResponse.ok(rotated));
    }

    @Operation(summary = "현재 기기 세션 로그아웃 (Refresh Token 폐기 및 쿠키 만료)")
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestBody(required = false) @Nullable RefreshTokenRequest bodyRequest,
            HttpServletRequest servletRequest
    ) {
        String rawRefreshToken = resolveRefreshToken(bodyRequest, servletRequest);
        authService.logout(currentUser.userId(), rawRefreshToken);
        ResponseCookie expiredCookie = buildRefreshCookie("", 0);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, expiredCookie.toString())
                .body(ApiResponse.ok());
    }

    private @Nullable String resolveRefreshToken(
            @Nullable RefreshTokenRequest bodyRequest,
            HttpServletRequest servletRequest
    ) {
        if (bodyRequest != null && StringUtils.hasText(bodyRequest.refreshToken())) {
            return bodyRequest.refreshToken().trim();
        }
        Cookie[] cookies = servletRequest.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (jwtProperties.refreshCookieName().equals(cookie.getName())
                        && StringUtils.hasText(cookie.getValue())) {
                    return cookie.getValue().trim();
                }
            }
        }
        return null;
    }

    private ClientRequestMetadata extractMetadata(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        String clientIp = StringUtils.hasText(forwardedFor)
                ? forwardedFor.split(",")[0].trim()
                : request.getRemoteAddr();
        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        return new ClientRequestMetadata(clientIp, userAgent);
    }

    private ResponseCookie buildRefreshCookie(String refreshToken, long maxAgeSeconds) {
        return ResponseCookie.from(jwtProperties.refreshCookieName(), refreshToken)
                .httpOnly(true)
                .secure(jwtProperties.cookieSecure())
                .sameSite("Lax")
                .path("/api/v1/auth")
                .maxAge(maxAgeSeconds)
                .build();
    }
}
