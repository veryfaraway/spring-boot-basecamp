package one.eone.app.domain.role;

/**
 * 특정 사용자에게 역할이 부여·회수되었음을 알린다. 해당 사용자의 권한 캐시만 무효화한다.
 */
public record UserRolesChangedEvent(Long userId) {
}
