package one.eone.app.global.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import one.eone.app.global.error.ErrorCode;
import one.eone.app.global.filter.MdcTraceFilter;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        boolean success,
        @Nullable T data,
        @Nullable ErrorDetail error,
        Instant timestamp,
        @Nullable String traceId
) {

    public static <T> ApiResponse<T> ok(@Nullable T data) {
        return new ApiResponse<>(true, data, null, Instant.now(), currentTraceId());
    }

    public static ApiResponse<Void> ok() {
        return new ApiResponse<>(true, null, null, Instant.now(), currentTraceId());
    }

    public static <T> ApiResponse<T> error(ErrorCode errorCode) {
        return error(errorCode, errorCode.getMessage(), List.of());
    }

    public static <T> ApiResponse<T> error(ErrorCode errorCode, String message) {
        return error(errorCode, message, List.of());
    }

    public static <T> ApiResponse<T> error(ErrorCode errorCode, List<FieldErrorDetail> fields) {
        return error(errorCode, errorCode.getMessage(), fields);
    }

    public static <T> ApiResponse<T> error(ErrorCode errorCode, String message, List<FieldErrorDetail> fields) {
        return new ApiResponse<>(
                false,
                null,
                new ErrorDetail(errorCode.getCode(), message, fields),
                Instant.now(),
                currentTraceId()
        );
    }

    private static @Nullable String currentTraceId() {
        return MDC.get(MdcTraceFilter.TRACE_ID_KEY);
    }

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record ErrorDetail(
            String code,
            String message,
            List<FieldErrorDetail> fields
    ) {
    }

    public record FieldErrorDetail(
            String field,
            @Nullable String rejectedValue,
            String reason
    ) {
    }
}
