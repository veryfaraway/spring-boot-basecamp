package one.eone.app.domain.user;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import one.eone.app.support.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class UserConcurrencyIntegrationTest {

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @AfterEach
    void tearDown() {
        userRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("동일 이메일로 10개 스레드가 동시에 회원가입을 요청하면 1건만 201 성공하고 9건은 500 없이 409 USER_001을 반환한다")
    void handlesConcurrentSignupWithSameEmailGracefully() throws Exception {
        int threadCount = 10;
        String payload = jsonMapper.writeValueAsString(
                new SignupRequest("RaceCondition@Eone.One", "StrongPass123!", "ConcurrentUser")
        );

        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<HttpResponse<String>> responses = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(threadCount)) {
            List<Callable<HttpResponse<String>>> tasks = new ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                tasks.add(() -> {
                    HttpRequest request = HttpRequest.newBuilder()
                            .uri(URI.create("http://localhost:" + port + "/api/v1/auth/signup"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(payload))
                            .build();
                    readyLatch.countDown();
                    assertThat(startLatch.await(10, TimeUnit.SECONDS)).isTrue();
                    return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                });
            }

            List<Future<HttpResponse<String>>> futures = tasks.stream()
                    .map(executor::submit)
                    .toList();

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            for (Future<HttpResponse<String>> future : futures) {
                responses.add(future.get(15, TimeUnit.SECONDS));
            }
        }

        long createdCount = responses.stream()
                .filter(res -> res.statusCode() == HttpStatus.CREATED.value())
                .count();
        long conflictCount = responses.stream()
                .filter(res -> res.statusCode() == HttpStatus.CONFLICT.value())
                .count();

        assertThat(createdCount).isEqualTo(1);
        assertThat(conflictCount).isEqualTo(threadCount - 1);

        for (HttpResponse<String> conflictRes : responses.stream()
                .filter(res -> res.statusCode() == HttpStatus.CONFLICT.value())
                .toList()) {
            JsonNode root = jsonMapper.readTree(conflictRes.body());
            assertThat(root.get("success").asBoolean()).isFalse();
            assertThat(root.get("error").get("code").asString()).isEqualTo(UserErrorCode.USER_DUPLICATE_EMAIL.getCode());
        }

        User saved = userRepository.findByEmailAndDeletedAtIsNull("racecondition@eone.one").orElseThrow();
        assertThat(passwordEncoder.matches("StrongPass123!", saved.getPasswordHash())).isTrue();
        assertThat(saved.getPasswordHash()).doesNotContain("StrongPass123!");
    }

    @Test
    @DisplayName("탈퇴(소프트 삭제) 처리된 이메일로는 다시 정상 회원가입이 가능하다")
    void allowsReSignupAfterSoftWithdrawal() throws Exception {
        String payload = jsonMapper.writeValueAsString(
                new SignupRequest("rejoin-user@eone.one", "StrongPass123!", "FirstAccount")
        );

        HttpResponse<String> firstRes = sendSignup(payload);
        assertThat(firstRes.statusCode()).isEqualTo(HttpStatus.CREATED.value());

        transactionTemplate.executeWithoutResult(status -> {
            User firstUser = userRepository.findByEmailAndDeletedAtIsNull("rejoin-user@eone.one").orElseThrow();
            firstUser.withdraw(Instant.now());
            userRepository.flush();
        });

        HttpResponse<String> secondRes = sendSignup(payload);
        assertThat(secondRes.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        assertThat(userRepository.count()).isEqualTo(2);
    }

    private HttpResponse<String> sendSignup(String payload) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/auth/signup"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
