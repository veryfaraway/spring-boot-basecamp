package one.eone.app.domain.role;

/**
 * 특정 역할의 권한 매핑이 변경되었음을 알린다. 해당 역할을 가진 모든 사용자의 권한 캐시가 무효화 대상이다.
 */
public record RolePermissionsChangedEvent(Long roleId) {
}
