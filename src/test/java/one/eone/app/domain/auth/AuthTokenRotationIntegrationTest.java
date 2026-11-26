package one.eone.app.domain.auth;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import one.eone.app.domain.user.SignupRequest;
import one.eone.app.domain.user.UserRepository;
import one.eone.app.global.security.SecurityErrorCode;
import one.eone.app.support.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AuthTokenRotationIntegrationTest {

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("Refresh Token 회전(RTR) 후 이전 토큰이 재사용되면 해당 세션 패밀리만 강제 폐기되고 다른 기기 세션은 유지된다")
    void detectsRefreshTokenReuseAndRevokesOnlyCompromisedFamily() throws Exception {
        postJson("/api/v1/auth/signup", new SignupRequest("rtr@eone.one", "ValidPass123!", "RtrUser"));

        // 기기 A 로그인 (패밀리 A)
        JsonNode deviceALogin = jsonMapper.readTree(
                postJson("/api/v1/auth/login", new LoginRequest("rtr@eone.one", "ValidPass123!")).body()
        ).get("data");
        String rtA1 = deviceALogin.get("refreshToken").asString();

        // 기기 B 로그인 (패밀리 B - 독립 세션)
        JsonNode deviceBLogin = jsonMapper.readTree(
                postJson("/api/v1/auth/login", new LoginRequest("rtr@eone.one", "ValidPass123!")).body()
        ).get("data");
        String rtB1 = deviceBLogin.get("refreshToken").asString();

        // DB에는 평문 토큰이 절대 저장되지 않고 해시만 존재해야 함
        assertThat(refreshTokenRepository.findByTokenHash(rtA1)).isEmpty();

        // 1. 기기 A 정상 회전: rtA1 -> rtA2 발급
        HttpResponse<String> rotateRes = postJson("/api/v1/auth/refresh", new RefreshTokenRequest(rtA1));
        assertThat(rotateRes.statusCode()).isEqualTo(HttpStatus.OK.value());
        String rtA2 = jsonMapper.readTree(rotateRes.body()).get("data").get("refreshToken").asString();
        assertThat(rtA2).isNotEqualTo(rtA1);

        // 2. 탈취 시나리오: 이미 사용된 rtA1으로 재갱신 시도 -> 401 AUTH_006 (REFRESH_TOKEN_REUSED)
        HttpResponse<String> reuseRes = postJson("/api/v1/auth/refresh", new RefreshTokenRequest(rtA1));
        assertThat(reuseRes.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(jsonMapper.readTree(reuseRes.body()).get("error").get("code").asString())
                .isEqualTo(AuthErrorCode.REFRESH_TOKEN_REUSED.getCode());

        // 3. 패밀리 A에 속한 최신 토큰 rtA2도 REQUIRES_NEW 커밋에 의해 영구 폐기되어 사용 불가해야 함
        HttpResponse<String> afterCompromiseRes = postJson("/api/v1/auth/refresh", new RefreshTokenRequest(rtA2));
        assertThat(afterCompromiseRes.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(jsonMapper.readTree(afterCompromiseRes.body()).get("error").get("code").asString())
                .isEqualTo(SecurityErrorCode.INVALID_TOKEN.getCode());

        // 4. 반면 다른 기기(패밀리 B)의 rtB1은 영향 없이 정상 회전됨
        HttpResponse<String> deviceBRotateRes = postJson("/api/v1/auth/refresh", new RefreshTokenRequest(rtB1));
        assertThat(deviceBRotateRes.statusCode()).isEqualTo(HttpStatus.OK.value());
    }

    @Test
    @DisplayName("SPA 쿠키 기반 갱신, 단일 기기 로그아웃 및 회원 탈퇴 시 전체 세션 일괄 폐기가 정상 동작한다")
    void supportsCookieRefreshSingleLogoutAndWithdrawalFullRevocation() throws Exception {
        postJson("/api/v1/auth/signup", new SignupRequest("session@eone.one", "ValidPass123!", "SessionUser"));

        // 기기 1 (쿠키 클라이언트) & 기기 2 로그인
        JsonNode login1 = jsonMapper.readTree(
                postJson("/api/v1/auth/login", new LoginRequest("session@eone.one", "ValidPass123!")).body()
        ).get("data");
        String at1 = login1.get("accessToken").asString();
        String rt1 = login1.get("refreshToken").asString();

        JsonNode login2 = jsonMapper.readTree(
                postJson("/api/v1/auth/login", new LoginRequest("session@eone.one", "ValidPass123!")).body()
        ).get("data");
        String rt2 = login2.get("refreshToken").asString();

        // 1. 바디 없이 HttpOnly 쿠키만으로 갱신 성공
        HttpRequest cookieRefreshReq = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/auth/refresh"))
                .header(HttpHeaders.COOKIE, "refresh_token=" + rt1)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> cookieRefreshRes = httpClient.send(cookieRefreshReq, HttpResponse.BodyHandlers.ofString());
        assertThat(cookieRefreshRes.statusCode()).isEqualTo(HttpStatus.OK.value());
        String rt1Rotated = jsonMapper.readTree(cookieRefreshRes.body()).get("data").get("refreshToken").asString();

        // 2. 기기 1 단일 로그아웃 -> Max-Age=0 쿠키 만료 및 기기 1 토큰 폐기, 기기 2는 유지
        HttpRequest logoutReq = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/auth/logout"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + at1)
                .header(HttpHeaders.COOKIE, "refresh_token=" + rt1Rotated)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> logoutRes = httpClient.send(logoutReq, HttpResponse.BodyHandlers.ofString());
        assertThat(logoutRes.statusCode()).isEqualTo(HttpStatus.OK.value());
        assertThat(logoutRes.headers().firstValue(HttpHeaders.SET_COOKIE).orElse("")).contains("Max-Age=0");

        assertThat(postJson("/api/v1/auth/refresh", new RefreshTokenRequest(rt1Rotated)).statusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED.value());

        // 기기 2는 여전히 유효 -> 회전 성공
        HttpResponse<String> rt2Rotate = postJson("/api/v1/auth/refresh", new RefreshTokenRequest(rt2));
        assertThat(rt2Rotate.statusCode()).isEqualTo(HttpStatus.OK.value());
        String rt2Next = jsonMapper.readTree(rt2Rotate.body()).get("data").get("refreshToken").asString();

        // 3. 회원 탈퇴(DELETE /api/v1/users/me) -> 남은 기기 2의 Refresh Token까지 전부 폐기
        HttpRequest withdrawReq = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/users/me"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + at1)
                .DELETE()
                .build();
        HttpResponse<String> withdrawRes = httpClient.send(withdrawReq, HttpResponse.BodyHandlers.ofString());
        assertThat(withdrawRes.statusCode()).isEqualTo(HttpStatus.OK.value());

        assertThat(postJson("/api/v1/auth/refresh", new RefreshTokenRequest(rt2Next)).statusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    private HttpResponse<String> postJson(String path, Object body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(body)))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
