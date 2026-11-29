package one.eone.app.domain.role;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;
import one.eone.app.domain.auth.LoginRequest;
import one.eone.app.domain.auth.RefreshTokenRepository;
import one.eone.app.domain.user.SignupRequest;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class RbacPermissionCacheIntegrationTest {

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private RbacService rbacService;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @AfterEach
    void tearDown() {
        Role userRole = roleRepository.findByCode("ROLE_USER").orElseThrow();
        rbacService.updateRolePermissions(userRole.getId(), Set.of("USER_READ", "USER_WRITE"));
        refreshTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
        var cache = cacheManager.getCache(CacheConfig.USER_PERMISSIONS_CACHE);
        if (cache != null) {
            cache.clear();
        }
    }

    @Test
    @DisplayName("신규 가입자는 기본 ROLE_USER 권한을 받으며, 관리자가 역할 권한을 수정하면 재로그인 없이 즉시 캐시가 갱신되어 반영된다")
    void reflectsRolePermissionChangesImmediatelyViaCacheEviction() throws Exception {
        // 1. 일반 사용자 & 관리자 가입
        JsonNode memberSignup = jsonMapper.readTree(
                postJson("/api/v1/auth/signup", new SignupRequest("member@eone.one", "ValidPass123!", "Member")).body()
        ).get("data");
        Long memberId = memberSignup.get("userId").asLong();

        JsonNode adminSignup = jsonMapper.readTree(
                postJson("/api/v1/auth/signup", new SignupRequest("admin@eone.one", "ValidPass123!", "Admin")).body()
        ).get("data");
        Long adminId = adminSignup.get("userId").asLong();
        rbacService.assignRoleToUser(adminId, "ROLE_ADMIN");

        String memberToken = loginAndGetAccessToken("member@eone.one", "ValidPass123!");
        String adminToken = loginAndGetAccessToken("admin@eone.one", "ValidPass123!");

        // 2. 일반 사용자 내 프로필 조회 -> ROLE_USER, USER_READ, USER_WRITE 확인 (캐시 적재)
        HttpResponse<String> meRes = getWithBearer("/api/v1/users/me", memberToken);
        assertThat(meRes.statusCode()).isEqualTo(HttpStatus.OK.value());
        assertThat(rbacService.resolveAuthorities(memberId).orElseThrow())
                .contains("ROLE_USER", "USER_READ", "USER_WRITE")
                .doesNotContain("ROLE_READ");

        // 3. 일반 사용자가 /api/v1/admin/roles 조회 시도 -> 403 AUTH_007 거부
        HttpResponse<String> forbiddenRes = getWithBearer("/api/v1/admin/roles", memberToken);
        assertThat(forbiddenRes.statusCode()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(jsonMapper.readTree(forbiddenRes.body()).get("error").get("code").asString())
                .isEqualTo(SecurityErrorCode.ACCESS_DENIED.getCode());

        // 4. 관리자가 ROLE_USER에 ROLE_READ 권한을 실시간 추가 -> 커밋 직후(AFTER_COMMIT) 권한 캐시 전체 무효화
        Role userRole = roleRepository.findByCode("ROLE_USER").orElseThrow();
        HttpResponse<String> updatePermRes = putWithBearer(
                "/api/v1/admin/roles/" + userRole.getId() + "/permissions",
                adminToken,
                new UpdateRolePermissionsRequest(Set.of("USER_READ", "USER_WRITE", "ROLE_READ"))
        );
        assertThat(updatePermRes.statusCode()).isEqualTo(HttpStatus.OK.value());

        // 5. 일반 사용자가 기존에 발급받아 둔 동일한 Access Token 그대로 재호출 -> 즉시 200 OK 통과!
        HttpResponse<String> allowedRes = getWithBearer("/api/v1/admin/roles", memberToken);
        assertThat(allowedRes.statusCode()).isEqualTo(HttpStatus.OK.value());
        assertThat(jsonMapper.readTree(allowedRes.body()).get("data").size()).isGreaterThanOrEqualTo(2);
    }

    private String loginAndGetAccessToken(String email, String password) throws Exception {
        HttpResponse<String> res = postJson("/api/v1/auth/login", new LoginRequest(email, password));
        return jsonMapper.readTree(res.body()).get("data").get("accessToken").asString();
    }

    private HttpResponse<String> getWithBearer(String path, String accessToken) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> putWithBearer(String path, String accessToken, Object body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(body)))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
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
