package one.eone.app.domain.audit;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;
import one.eone.app.domain.auth.AuthErrorCode;
import one.eone.app.domain.auth.LoginRequest;
import one.eone.app.domain.auth.RefreshTokenRepository;
import one.eone.app.domain.auth.RefreshTokenRequest;
import one.eone.app.domain.role.RbacService;
import one.eone.app.domain.role.Role;
import one.eone.app.domain.role.RoleRepository;
import one.eone.app.domain.role.UpdateRolePermissionsRequest;
import one.eone.app.domain.user.SignupRequest;
import one.eone.app.domain.user.UserRepository;
import one.eone.app.support.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
class SecurityProtectionAndAuditIntegrationTest {

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private RbacService rbacService;

    @Autowired
    private JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        auditLogRepository.deleteAllInBatch();
    }

    @AfterEach
    void tearDown() {
        Role userRole = roleRepository.findByCode("ROLE_USER").orElseThrow();
        rbacService.updateRolePermissions(userRole.getId(), Set.of("USER_READ", "USER_WRITE"));
        auditLogRepository.deleteAllInBatch();
        refreshTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("연속 5회 로그인 실패 시 계정이 일시 잠금되어 올바른 비밀번호도 차단되며 모든 보안 이벤트가 audit_logs에 기록된다")
    void locksAccountAfterFiveFailuresAndPersistsAuditLogs() throws Exception {
        postJson("/api/v1/auth/signup", new SignupRequest("lockme@eone.one", "CorrectPass123!", "LockTarget"));

        // 1~4회 실패 -> 401 AUTH_001
        for (int attempt = 1; attempt <= 4; attempt++) {
            HttpResponse<String> res = postJson(
                    "/api/v1/auth/login",
                    new LoginRequest("lockme@eone.one", "WrongPass-" + attempt)
            );
            assertThat(res.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
            assertThat(jsonMapper.readTree(res.body()).get("error").get("code").asString())
                    .isEqualTo(AuthErrorCode.INVALID_CREDENTIALS.getCode());
        }

        // 5회째 실패 -> 즉시 계정 잠금 (423 AUTH_002)
        HttpResponse<String> fifthRes = postJson(
                "/api/v1/auth/login",
                new LoginRequest("lockme@eone.one", "WrongPass-5")
        );
        assertThat(fifthRes.statusCode()).isEqualTo(HttpStatus.LOCKED.value());
        assertThat(jsonMapper.readTree(fifthRes.body()).get("error").get("code").asString())
                .isEqualTo(AuthErrorCode.ACCOUNT_LOCKED.getCode());

        // 잠금 상태에서 올바른 비밀번호 입력 -> 여전히 423 AUTH_002로 차단!
        HttpResponse<String> lockedCorrectPwRes = postJson(
                "/api/v1/auth/login",
                new LoginRequest("lockme@eone.one", "CorrectPass123!")
        );
        assertThat(lockedCorrectPwRes.statusCode()).isEqualTo(HttpStatus.LOCKED.value());

        assertThat(auditLogRepository.findAllByEventTypeOrderByIdAsc(SecurityAuditEventType.LOGIN_FAILED))
                .hasSize(6);
        assertThat(auditLogRepository.findAllByEventTypeOrderByIdAsc(SecurityAuditEventType.ACCOUNT_LOCKED))
                .hasSize(1);
    }

    @Test
    @DisplayName("로그인 성공, 토큰 재사용 탐지, 권한 변경 감사 로그 기록 및 Actuator/OpenAPI 노출 정책을 검증한다")
    void recordsAuditEventsAcrossLifecycleAndProtectsOperationalEndpoints() throws Exception {
        JsonNode adminSignup = jsonMapper.readTree(
                postJson("/api/v1/auth/signup", new SignupRequest("ops-admin@eone.one", "ValidPass123!", "OpsAdmin")).body()
        ).get("data");
        rbacService.assignRoleToUser(adminSignup.get("userId").asLong(), "ROLE_ADMIN");
        auditLogRepository.deleteAllInBatch();

        // 1. 로그인 성공 -> LOGIN_SUCCESS 감사 로그
        JsonNode loginData = jsonMapper.readTree(
                postJson("/api/v1/auth/login", new LoginRequest("ops-admin@eone.one", "ValidPass123!")).body()
        ).get("data");
        String accessToken = loginData.get("accessToken").asString();
        String rt1 = loginData.get("refreshToken").asString();

        // 2. 역할 권한 수정 -> ROLE_PERMISSIONS_UPDATED 감사 로그 (actorId 기록 포함)
        Role userRole = roleRepository.findByCode("ROLE_USER").orElseThrow();
        HttpRequest putReq = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/admin/roles/" + userRole.getId() + "/permissions"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(
                        new UpdateRolePermissionsRequest(Set.of("USER_READ"))
                )))
                .build();
        assertThat(httpClient.send(putReq, HttpResponse.BodyHandlers.ofString()).statusCode())
                .isEqualTo(HttpStatus.OK.value());

        // 3. 토큰 회전 후 구 토큰 재전송 -> REFRESH_TOKEN_REUSE_DETECTED 감사 로그
        assertThat(postJson("/api/v1/auth/refresh", new RefreshTokenRequest(rt1)).statusCode())
                .isEqualTo(HttpStatus.OK.value());
        assertThat(postJson("/api/v1/auth/refresh", new RefreshTokenRequest(rt1)).statusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED.value());

        assertThat(auditLogRepository.findAllByEventTypeOrderByIdAsc(SecurityAuditEventType.LOGIN_SUCCESS))
                .hasSize(1);
        assertThat(auditLogRepository.findAllByEventTypeOrderByIdAsc(SecurityAuditEventType.ROLE_PERMISSIONS_UPDATED))
                .singleElement()
                .satisfies(log -> assertThat(log.getActorId()).isEqualTo(adminSignup.get("userId").asLong()));
        assertThat(auditLogRepository.findAllByEventTypeOrderByIdAsc(SecurityAuditEventType.REFRESH_TOKEN_REUSE_DETECTED))
                .hasSize(1);

        // 4. Actuator /actuator/health 공개 및 /actuator/env 비노출, OpenAPI /v3/api-docs 정상 응답 확인
        HttpResponse<String> healthRes = getPublic("/actuator/health");
        assertThat(healthRes.statusCode()).isEqualTo(HttpStatus.OK.value());
        assertThat(jsonMapper.readTree(healthRes.body()).get("status").asString()).isEqualTo("UP");

        HttpResponse<String> envRes = getPublic("/actuator/env");
        assertThat(envRes.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());

        HttpResponse<String> openApiRes = getPublic("/v3/api-docs");
        assertThat(openApiRes.statusCode()).isEqualTo(HttpStatus.OK.value());
        assertThat(openApiRes.body()).contains("bearerAuth");
    }

    private HttpResponse<String> getPublic(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .GET()
                .build();
        return httpClient.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postJson(String path, Object body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(body)))
                .build();
        return httpClient.send(req, HttpResponse.BodyHandlers.ofString());
    }
}
