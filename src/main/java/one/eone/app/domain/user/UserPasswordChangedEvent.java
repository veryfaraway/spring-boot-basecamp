package one.eone.app.domain.user;

/**
 * 비밀번호가 변경되었음을 알린다. 같은 트랜잭션 안에서 기존 세션(Refresh Token) 전체를 폐기하는 데 쓰인다.
 */
public record UserPasswordChangedEvent(Long userId) {
}
