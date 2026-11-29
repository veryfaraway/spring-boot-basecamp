package one.eone.app.global.error;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import one.eone.app.global.common.ApiResponse;
import one.eone.app.global.config.JacksonConfig;
import one.eone.app.global.filter.MdcTraceFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = GlobalExceptionHandlerSliceTest.TestProbeController.class)
@Import({
        JacksonConfig.class,
        MdcTraceFilter.class,
        GlobalExceptionHandler.class,
        GlobalExceptionHandlerSliceTest.TestProbeController.class,
        GlobalExceptionHandlerSliceTest.ProbeSecurityConfig.class
})
class GlobalExceptionHandlerSliceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    @DisplayName("성공 응답은 ApiResponse 봉투와 X-Trace-Id 헤더 및 MDC traceId를 일관되게 반환한다")
    void returnsUnifiedSuccessEnvelopeWithTraceId() throws Exception {
        mockMvc.perform(get("/test/probe/ok").header(MdcTraceFilter.TRACE_ID_HEADER, "trace-req-001"))
                .andExpect(status().isOk())
                .andExpect(header().string(MdcTraceFilter.TRACE_ID_HEADER, "trace-req-001"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("pong"))
                .andExpect(jsonPath("$.error").doesNotExist())
                .andExpect(jsonPath("$.timestamp", not(emptyOrNullString())))
                .andExpect(jsonPath("$.traceId").value("trace-req-001"));
    }

    @Test
    @DisplayName("유효하지 않은 X-Trace-Id 헤더가 유입되면 안전한 신규 traceId로 교체한다")
    void replacesUnsafeIncomingTraceId() throws Exception {
        mockMvc.perform(get("/test/probe/ok").header(MdcTraceFilter.TRACE_ID_HEADER, "bad\nheader\rattack"))
                .andExpect(status().isOk())
                .andExpect(header().string(MdcTraceFilter.TRACE_ID_HEADER, not("bad\nheader\rattack")))
                .andExpect(jsonPath("$.traceId", not(emptyOrNullString())));
    }

    @Test
    @DisplayName("BusinessException 발생 시 정의된 HTTP 상태 코드와 ErrorCode를 반환한다")
    void handlesBusinessException() throws Exception {
        mockMvc.perform(get("/test/probe/business-error"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(CommonErrorCode.CONFLICT_STATE.getCode()))
                .andExpect(jsonPath("$.error.message").value("이미 처리된 요청입니다."))
                .andExpect(jsonPath("$.traceId", not(emptyOrNullString())));
    }

    @Test
    @DisplayName("입력 검증 실패 시 필드 에러 목록을 반환하고 민감 필드(password)의 입력값은 마스킹한다")
    void handlesValidationErrorsAndRedactsSensitiveFields() throws Exception {
        String payload = jsonMapper.writeValueAsString(new SampleRequest("not-an-email", "123"));

        mockMvc.perform(post("/test/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(CommonErrorCode.INVALID_INPUT_VALUE.getCode()))
                .andExpect(jsonPath("$.error.fields", hasSize(2)))
                .andExpect(jsonPath("$.error.fields[?(@.field == 'password')].rejectedValue").value("[REDACTED]"));
    }

    @Test
    @DisplayName("알 수 없는 JSON 필드가 포함되어도 Jackson 3 커스터마이저 설정에 의해 무시된다")
    void ignoresUnknownJsonProperties() throws Exception {
        String payloadWithUnknownField = """
                {
                  "email": "user@eone.one",
                  "password": "ValidPassword123!",
                  "unexpectedClientField": "ignored"
                }
                """;

        mockMvc.perform(post("/test/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadWithUnknownField))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("user@eone.one"));
    }

    @Test
    @DisplayName("깨진 JSON 본문 요청 시 400 COMMON_002 응답을 반환한다")
    void handlesMalformedJson() throws Exception {
        mockMvc.perform(post("/test/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{broken-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(CommonErrorCode.INVALID_TYPE_VALUE.getCode()));
    }

    @Test
    @DisplayName("미처리 런타임 예외는 내부 메시지를 노출하지 않고 500 COMMON_500으로 응답한다")
    void handlesUnexpectedExceptionSafely() throws Exception {
        mockMvc.perform(get("/test/probe/unexpected-error"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(CommonErrorCode.INTERNAL_SERVER_ERROR.getCode()))
                .andExpect(jsonPath("$.error.message").value(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage()));
    }

    @Test
    @DisplayName("서비스에서 번역되지 않은 DataIntegrityViolationException은 500이 아니라 409 COMMON_005로 응답하고 SQL 상세를 숨긴다")
    void translatesUnhandledDataIntegrityViolationTo409() throws Exception {
        mockMvc.perform(get("/test/probe/integrity-violation"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(CommonErrorCode.CONFLICT_STATE.getCode()))
                .andExpect(jsonPath("$.error.message").value(CommonErrorCode.CONFLICT_STATE.getMessage()));
    }

    @Test
    @DisplayName("지원하지 않는 Content-Type 요청은 415 COMMON_006 ApiResponse로 응답한다")
    void handlesUnsupportedMediaType() throws Exception {
        mockMvc.perform(post("/test/probe/validate")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("email=a@b.c"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE.getCode()));
    }

    record SampleRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8) String password
    ) {
    }

    @RestController
    @RequestMapping("/test/probe")
    static class TestProbeController {

        @GetMapping("/ok")
        ApiResponse<String> ok() {
            return ApiResponse.ok("pong");
        }

        @GetMapping("/business-error")
        ApiResponse<Void> businessError() {
            throw new BusinessException(CommonErrorCode.CONFLICT_STATE, "이미 처리된 요청입니다.");
        }

        @PostMapping("/validate")
        ApiResponse<String> validate(@Valid @RequestBody SampleRequest request) {
            return ApiResponse.ok(request.email());
        }

        @GetMapping("/unexpected-error")
        ApiResponse<Void> unexpectedError() {
            throw new IllegalStateException("DB internal SQL syntax detail leaked");
        }

        @GetMapping("/integrity-violation")
        ApiResponse<Void> integrityViolation() {
            throw new DataIntegrityViolationException(
                    "duplicate key value violates unique constraint \"uk_roles_code\"");
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeSecurityConfig {

        @Bean
        SecurityFilterChain probeSecurityFilterChain(HttpSecurity http) throws Exception {
            return http
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                    .build();
        }
    }
}
