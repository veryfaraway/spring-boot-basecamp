package one.eone.app.domain.auth;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import one.eone.app.domain.audit.AuditLogRepository;
import one.eone.app.domain.audit.SecurityAuditEventType;
import one.eone.app.domain.user.SignupRequest;
import one.eone.app.domain.user.UpdateUserProfileRequest;
import one.eone.app.domain.user.User;
import one.eone.app.domain.user.UserRepository;
import one.eone.app.global.config.CacheConfig;
import one.eone.app.global.security.SecurityErrorCode;
import one.eone.app.support.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v1.1.0 운영 하드닝 회귀 테스트: 세션 무효화, IP 위조 방지, 로그인 실패 Lost Update, CORS, 토큰 정리.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class SessionHardeningIntegrationTest {

    private static final String PASSWORD = "ValidPass123!";

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private RefreshTokenCleanupJob refreshTokenCleanupJob;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @AfterEach
    void tearDown() {
        auditLogRepository.deleteAllInBatch();
        refreshTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
        var cache = cacheManager.getCache(CacheConfig.USER_PERMISSIONS_CACHE);
        if (cache != null) {
            cache.clear();
        }
    }

    @Test
    @DisplayName("탈퇴 후에는 아직 만료되지 않은 Access Token이라도 즉시 401 AUTH_004로 거부된다 (권한 캐시 AFTER_COMMIT 축출)")
    void rejectsUnexpiredAccessTokenRightAfterWithdrawal() throws Exception {
        signup("withdraw@eone.one");
        String accessToken = login("withdraw@eone.one", PASSWORD).get("accessToken").asString();

        // 1. 정상 호출로 권한 캐시를 먼저 적재해 둔다 (캐시가 남아 있으면 탈퇴 후에도 통과하는 버그 재현 조건)
        assertThat(send(bearer("/api/v1/users/me", accessToken).GET()).statusCode())
                .isEqualTo(HttpStatus.OK.value());

        // 2. 탈퇴
        assertThat(send(bearer("/api/v1/users/me", accessToken).DELETE()).statusCode())
                .isEqualTo(HttpStatus.OK.value());

        // 3. 같은 Access Token 재사용 -> 필터 단에서 401 AUTH_004
        HttpResponse<String> afterWithdraw = send(bearer("/api/v1/users/me", accessToken).GET());
        assertThat(afterWithdraw.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(errorCode(afterWithdraw)).isEqualTo(SecurityErrorCode.INVALID_TOKEN.getCode());
    }

    @Test
    @DisplayName("비밀번호를 변경하면 모든 기기의 Refresh Token이 폐기되고 PASSWORD_CHANGED 감사 로그가 남는다")
    void revokesAllRefreshTokensOnPasswordChange() throws Exception {
        Long userId = signup("pw-change@eone.one");
        JsonNode deviceA = login("pw-change@eone.one", PASSWORD);
        JsonNode deviceB = login("pw-change@eone.one", PASSWORD);

        HttpResponse<String> changeRes = send(bearer("/api/v1/users/me", deviceA.get("accessToken").asString())
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .method("PATCH", body(new UpdateUserProfileRequest(null, PASSWORD, "NewValidPass456!"))));
        assertThat(changeRes.statusCode()).isEqualTo(HttpStatus.OK.value());

        for (JsonNode device : List.of(deviceA, deviceB)) {
            HttpResponse<String> refreshRes = postJson(
                    "/api/v1/auth/refresh",
                    new RefreshTokenRequest(device.get("refreshToken").asString())
            );
            assertThat(refreshRes.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
            assertThat(errorCode(refreshRes)).isEqualTo(SecurityErrorCode.INVALID_TOKEN.getCode());
        }

        assertThat(postJson("/api/v1/auth/login", new LoginRequest("pw-change@eone.one", "NewValidPass456!")).statusCode())
                .isEqualTo(HttpStatus.OK.value());
        assertThat(auditLogRepository.findAllByEventTypeOrderByIdAsc(SecurityAuditEventType.PASSWORD_CHANGED))
                .singleElement()
                .satisfies(log -> assertThat(log.getActorId()).isEqualTo(userId));
    }

    @Test
    @DisplayName("클라이언트가 X-Forwarded-For를 위조해도 감사 로그와 Refresh Token에는 실제 접속 IP가 기록된다")
    void ignoresSpoofedForwardedForHeader() throws Exception {
        signup("xff@eone.one");
        String spoofedIp = "203.0.113.77";

        HttpResponse<String> loginRes = send(HttpRequest.newBuilder()
                .uri(uri("/api/v1/auth/login"))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header("X-Forwarded-For", spoofedIp)
                .POST(body(new LoginRequest("xff@eone.one", PASSWORD))));
        assertThat(loginRes.statusCode()).isEqualTo(HttpStatus.OK.value());

        assertThat(auditLogRepository.findAllByEventTypeOrderByIdAsc(SecurityAuditEventType.LOGIN_SUCCESS))
                .singleElement()
                .satisfies(log -> assertThat(log.getClientIp())
                        .isNotEqualTo(spoofedIp)
                        .isIn("127.0.0.1", "0:0:0:0:0:0:0:1"));
        assertThat(refreshTokenRepository.findAll())
                .allSatisfy(token -> assertThat(token.getClientIp()).isNotEqualTo(spoofedIp));
    }

    @Test
    @DisplayName("동시에 쏟아지는 틀린 비밀번호 요청에도 실패 횟수가 유실되지 않아 정확히 4번만 401이고 나머지는 423으로 잠긴다")
    void countsConcurrentLoginFailuresWithoutLostUpdate() throws Exception {
        signup("brute@eone.one");
        int threadCount = 8;

        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(threadCount)) {
            for (int i = 0; i < threadCount; i++) {
                int attempt = i;
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return postJson("/api/v1/auth/login", new LoginRequest("brute@eone.one", "Wrong-" + attempt))
                            .statusCode();
                }));
            }
            ready.await();
            start.countDown();
        }

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> result : results) {
            statuses.add(result.get());
        }

        assertThat(statuses).filteredOn(s -> s == HttpStatus.UNAUTHORIZED.value()).hasSize(4);
        assertThat(statuses).filteredOn(s -> s == HttpStatus.LOCKED.value()).hasSize(threadCount - 4);

        User user = userRepository.findByEmailAndDeletedAtIsNull("brute@eone.one").orElseThrow();
        assertThat(user.isCurrentlyLocked(Instant.now())).isTrue();
        assertThat(user.getFailedLoginAttempts()).isGreaterThanOrEqualTo(AuthService.MAX_FAILED_LOGIN_ATTEMPTS);
    }

    @Test
    @DisplayName("허용된 Origin의 CORS preflight만 자격 증명 허용 헤더를 받고, 그 외 Origin은 403으로 차단된다")
    void allowsCorsPreflightOnlyForConfiguredOrigin() throws Exception {
        HttpResponse<String> allowed = send(preflight("http://localhost:5173"));
        assertThat(allowed.statusCode()).isEqualTo(HttpStatus.OK.value());
        assertThat(allowed.headers().firstValue(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
                .hasValue("http://localhost:5173");
        assertThat(allowed.headers().firstValue(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS))
                .hasValue("true");

        HttpResponse<String> denied = send(preflight("https://evil.example"));
        assertThat(denied.statusCode()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(denied.headers().firstValue(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isEmpty();
    }

    @Test
    @DisplayName("정리 작업은 만료된 Refresh Token만 삭제하고 유효한 토큰은 남긴다")
    void purgesOnlyExpiredRefreshTokens() throws Exception {
        Long userId = signup("cleanup@eone.one");
        login("cleanup@eone.one", PASSWORD);
        Instant now = Instant.now();
        refreshTokenRepository.save(RefreshToken.issue(
                userId,
                UUID.randomUUID().toString(),
                "expired-" + UUID.randomUUID(),
                now.minus(Duration.ofHours(1)),
                null,
                null,
                now.minus(Duration.ofDays(15))
        ));
        assertThat(refreshTokenRepository.count()).isEqualTo(2);

        int deleted = refreshTokenCleanupJob.purgeExpiredTokens();

        assertThat(deleted).isEqualTo(1);
        assertThat(refreshTokenRepository.findAll())
                .singleElement()
                .satisfies(token -> assertThat(token.isExpired(Instant.now())).isFalse());
    }

    private Long signup(String email) throws Exception {
        HttpResponse<String> res = postJson("/api/v1/auth/signup", new SignupRequest(email, PASSWORD, "Tester"));
        assertThat(res.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        return jsonMapper.readTree(res.body()).get("data").get("userId").asLong();
    }

    private JsonNode login(String email, String password) throws Exception {
        HttpResponse<String> res = postJson("/api/v1/auth/login", new LoginRequest(email, password));
        assertThat(res.statusCode()).isEqualTo(HttpStatus.OK.value());
        return jsonMapper.readTree(res.body()).get("data");
    }

    private HttpRequest.Builder preflight(String origin) {
        return HttpRequest.newBuilder()
                .uri(uri("/api/v1/auth/login"))
                .header("Origin", origin)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody());
    }

    private HttpRequest.Builder bearer(String path, String accessToken) {
        return HttpRequest.newBuilder()
                .uri(uri(path))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    private HttpResponse<String> postJson(String path, Object payload) throws Exception {
        return send(HttpRequest.newBuilder()
                .uri(uri(path))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .POST(body(payload)));
    }

    private HttpRequest.BodyPublisher body(Object payload) {
        return HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(payload));
    }

    private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String errorCode(HttpResponse<String> response) {
        return jsonMapper.readTree(response.body()).get("error").get("code").asString();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
