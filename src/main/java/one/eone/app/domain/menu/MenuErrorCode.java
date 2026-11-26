package one.eone.app.domain.menu;

import one.eone.app.global.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum MenuErrorCode implements ErrorCode {

    MENU_NOT_FOUND(HttpStatus.NOT_FOUND, "MENU_001", "메뉴를 찾을 수 없습니다."),
    DUPLICATE_MENU_CODE(HttpStatus.CONFLICT, "MENU_002", "이미 사용 중인 메뉴 코드입니다."),
    INVALID_MENU_HIERARCHY(HttpStatus.BAD_REQUEST, "MENU_003", "자기 자신이나 하위 메뉴를 상위 메뉴로 지정할 수 없습니다."),
    MENU_HAS_CHILDREN(HttpStatus.CONFLICT, "MENU_004", "하위 메뉴가 존재하는 메뉴는 삭제할 수 없습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    MenuErrorCode(HttpStatus status, String code, String message) {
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
