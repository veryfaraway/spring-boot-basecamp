package one.eone.app.domain.menu;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import one.eone.app.domain.auth.LoginRequest;
import one.eone.app.domain.auth.RefreshTokenRepository;
import one.eone.app.domain.role.RbacService;
import one.eone.app.domain.user.SignupRequest;
import one.eone.app.domain.user.UserRepository;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class MenuIntegrationTest {

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private RbacService rbacService;

    @Autowired
    private MenuRepository menuRepository;

    @Autowired
    private MenuCacheStore menuCacheStore;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @AfterEach
    void tearDown() {
        jdbcTemplate.execute("DELETE FROM menus WHERE code LIKE 'CUSTOM_%'");
        menuCacheStore.evictMenuCache();
        refreshTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("권한별 시드 메뉴 트리 필터링과 관리자 메뉴 등록·순환참조 차단·하위메뉴 보호 삭제가 정상 동작한다")
    void filtersMenusByPermissionAndValidatesHierarchyAndCacheEviction() throws Exception {
        // 1. 일반 사용자 & 관리자 준비
        postJson("/api/v1/auth/signup", new SignupRequest("menu-user@eone.one", "ValidPass123!", "MenuUser"));
        JsonNode adminSignup = jsonMapper.readTree(
                postJson("/api/v1/auth/signup", new SignupRequest("menu-admin@eone.one", "ValidPass123!", "MenuAdmin")).body()
        ).get("data");
        rbacService.assignRoleToUser(adminSignup.get("userId").asLong(), "ROLE_ADMIN");

        String userToken = login("menu-user@eone.one", "ValidPass123!");
        String adminToken = login("menu-admin@eone.one", "ValidPass123!");

        // 2. 일반 사용자 메뉴 조회: DASHBOARD, MY_PROFILE만 노출되고 SYSTEM_ADMIN 폴더는 비어 있으므로 숨겨짐
        JsonNode userMenus = jsonMapper.readTree(getWithBearer("/api/v1/menus/me", userToken).body()).get("data");
        assertThat(userMenus.size()).isEqualTo(2);
        assertThat(userMenus.get(0).get("code").asString()).isEqualTo("DASHBOARD");
        assertThat(userMenus.get(1).get("code").asString()).isEqualTo("MY_PROFILE");

        // 3. 관리자 메뉴 조회: SYSTEM_ADMIN 폴더와 하위 3개 관리 메뉴까지 포함해 총 3개 루트 노출
        JsonNode adminMenus = jsonMapper.readTree(getWithBearer("/api/v1/menus/me", adminToken).body()).get("data");
        assertThat(adminMenus.size()).isEqualTo(3);
        assertThat(adminMenus.get(2).get("code").asString()).isEqualTo("SYSTEM_ADMIN");
        assertThat(adminMenus.get(2).get("children").size()).isEqualTo(3);

        // 4. 관리자가 신규 루트 메뉴(CUSTOM_PARENT)와 하위 메뉴(CUSTOM_CHILD) 추가 -> 캐시 즉시 무효화 반영
        HttpResponse<String> parentRes = postWithBearer(
                "/api/v1/admin/menus",
                adminToken,
                new CreateMenuRequest(null, "CUSTOM_PARENT", "커스텀 그룹", "/custom", "folder", 20, null, true)
        );
        assertThat(parentRes.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        Long parentId = jsonMapper.readTree(parentRes.body()).get("data").get("id").asLong();

        HttpResponse<String> childRes = postWithBearer(
                "/api/v1/admin/menus",
                adminToken,
                new CreateMenuRequest(parentId, "CUSTOM_CHILD", "커스텀 하위", "/custom/child", "file", 1, null, true)
        );
        assertThat(childRes.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        Long childId = jsonMapper.readTree(childRes.body()).get("data").get("id").asLong();

        // 캐시가 즉시 비워져 일반 사용자 조회에도 CUSTOM_PARENT -> CUSTOM_CHILD가 바로 나타나야 함
        JsonNode refreshedUserMenus = jsonMapper.readTree(getWithBearer("/api/v1/menus/me", userToken).body()).get("data");
        assertThat(refreshedUserMenus.size()).isEqualTo(3);

        // 5. 부모 메뉴의 상위 메뉴를 자신의 자식(childId)으로 변경 시도 -> 순환 참조 400 MENU_003 차단!
        HttpResponse<String> cycleRes = patchWithBearer(
                "/api/v1/admin/menus/" + parentId,
                adminToken,
                new UpdateMenuRequest(childId, "커스텀 그룹", "/custom", "folder", 20, null, true)
        );
        assertThat(cycleRes.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(jsonMapper.readTree(cycleRes.body()).get("error").get("code").asString())
                .isEqualTo(MenuErrorCode.INVALID_MENU_HIERARCHY.getCode());

        // 6. 자식이 남아 있는 상태에서 부모 메뉴 삭제 시도 -> 409 MENU_004 차단!
        HttpResponse<String> deleteParentFail = deleteWithBearer("/api/v1/admin/menus/" + parentId, adminToken);
        assertThat(deleteParentFail.statusCode()).isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(jsonMapper.readTree(deleteParentFail.body()).get("error").get("code").asString())
                .isEqualTo(MenuErrorCode.MENU_HAS_CHILDREN.getCode());

        // 7. 자식 삭제 후 부모 삭제 -> 정상 200 OK
        assertThat(deleteWithBearer("/api/v1/admin/menus/" + childId, adminToken).statusCode())
                .isEqualTo(HttpStatus.OK.value());
        assertThat(deleteWithBearer("/api/v1/admin/menus/" + parentId, adminToken).statusCode())
                .isEqualTo(HttpStatus.OK.value());
        assertThat(menuRepository.existsById(parentId)).isFalse();
    }

    private String login(String email, String password) throws Exception {
        HttpResponse<String> res = postJson("/api/v1/auth/login", new LoginRequest(email, password));
        return jsonMapper.readTree(res.body()).get("data").get("accessToken").asString();
    }

    private HttpResponse<String> getWithBearer(String path, String token) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .GET()
                .build();
        return httpClient.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postWithBearer(String path, String token, Object body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(body)))
                .build();
        return httpClient.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> patchWithBearer(String path, String token, Object body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(body)))
                .build();
        return httpClient.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> deleteWithBearer(String path, String token) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .DELETE()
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
