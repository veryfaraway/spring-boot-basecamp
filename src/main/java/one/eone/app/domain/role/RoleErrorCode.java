package one.eone.app.domain.role;

import one.eone.app.global.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum RoleErrorCode implements ErrorCode {

    ROLE_NOT_FOUND(HttpStatus.NOT_FOUND, "ROLE_001", "역할을 찾을 수 없습니다."),
    PERMISSION_NOT_FOUND(HttpStatus.BAD_REQUEST, "ROLE_002", "존재하지 않는 권한 코드가 포함되어 있습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    RoleErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }

    @Override
    public HttpStatus getStatus() {
        return status;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }
}
