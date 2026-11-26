package one.eone.app.domain.auth;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import one.eone.app.domain.user.SignupRequest;
import one.eone.app.domain.user.UserRepository;
import one.eone.app.global.security.JwtTokenProvider;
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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AuthLoginIntegrationTest {

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @AfterEach
    void tearDown() {
        userRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("회원가입 후 올바른 자격증명으로 로그인하면 Access/Refresh 토큰과 HttpOnly 쿠키를 발급한다")
    void logsInAndIssuesTokensWithHttpOnlyCookie() throws Exception {
        postJson("/api/v1/auth/signup", new SignupRequest("login@eone.one", "ValidPass123!", "LoginUser"));

        HttpResponse<String> loginRes = postJson(
                "/api/v1/auth/login",
                new LoginRequest("Login@Eone.One", "ValidPass123!")
        );

        assertThat(loginRes.statusCode()).isEqualTo(HttpStatus.OK.value());
        String setCookie = loginRes.headers().firstValue(HttpHeaders.SET_COOKIE).orElse("");
        assertThat(setCookie).contains("refresh_token=").contains("HttpOnly").contains("SameSite=Lax");

        JsonNode data = jsonMapper.readTree(loginRes.body()).get("data");
        String accessToken = data.get("accessToken").asString();
        assertThat(data.get("tokenType").asString()).isEqualTo("Bearer");
        assertThat(data.get("refreshToken").asString()).isNotBlank();

        Jwt decoded = jwtTokenProvider.decodeAndValidate(accessToken);
        assertThat(decoded.getClaimAsString("email")).isEqualTo("login@eone.one");
    }

    @Test
    @DisplayName("비밀번호가 틀리거나 존재하지 않는 이메일로 로그인 시 동일한 401 AUTH_001을 반환한다")
    void returnsUnifiedInvalidCredentialsForWrongPasswordOrMissingUser() throws Exception {
        postJson("/api/v1/auth/signup", new SignupRequest("member@eone.one", "ValidPass123!", "Member"));

        HttpResponse<String> wrongPwRes = postJson(
                "/api/v1/auth/login",
                new LoginRequest("member@eone.one", "WrongPassword!")
        );
        HttpResponse<String> missingUserRes = postJson(
                "/api/v1/auth/login",
                new LoginRequest("ghost@eone.one", "WrongPassword!")
        );

        assertThat(wrongPwRes.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(missingUserRes.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(jsonMapper.readTree(wrongPwRes.body()).get("error").get("code").asString())
                .isEqualTo(AuthErrorCode.INVALID_CREDENTIALS.getCode());
        assertThat(jsonMapper.readTree(missingUserRes.body()).get("error").get("code").asString())
                .isEqualTo(AuthErrorCode.INVALID_CREDENTIALS.getCode());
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
