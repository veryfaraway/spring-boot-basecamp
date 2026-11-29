package one.eone.app.domain.user;

/**
 * Spring Data 커스텀 프래그먼트: 이미 영속성 컨텍스트에 올라온 {@link User}를 행 잠금과 함께 다시 읽는다.
 */
public interface UserLockingRepository {

    /**
     * {@code SELECT ... FOR UPDATE}로 최신 상태를 다시 읽어 {@code user}를 덮어쓴다.
     *
     * <p>{@code @Lock(PESSIMISTIC_WRITE)} 쿼리 메서드만으로는 부족하다. 대상 엔티티가 이미 1차 캐시에 있으면
     * Hibernate는 잠금은 걸어도 이미 관리 중인 인스턴스를 그대로 돌려주므로, 다른 트랜잭션이 커밋한
     * 최신 값(예: {@code failed_login_attempts})을 보지 못하고 Lost Update가 그대로 남는다.
     */
    User refreshWithPessimisticLock(User user);
}
