package one.eone.app.domain.role;

import one.eone.app.domain.user.UserWithdrawnEvent;
import one.eone.app.global.config.CacheConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 사용자 권한 캐시({@link CacheConfig#USER_PERMISSIONS_CACHE})를 <strong>트랜잭션 커밋 이후</strong>에 무효화한다.
 *
 * <p>{@code @Transactional} 메서드에 {@code @CacheEvict}를 함께 붙이면 축출 시점이 커밋 전이 될 수 있다.
 * 그 틈에 들어온 요청은 아직 커밋되지 않은 옛 데이터를 DB에서 읽어 캐시에 다시 적재하고,
 * 이 "오염된" 값은 TTL(10분)이 끝날 때까지 남는다. {@code AFTER_COMMIT} 단계에서 축출하면 이 창이 사라진다.
 *
 * <p>{@code fallbackExecution = true}: 트랜잭션 밖에서 발행된 이벤트도 즉시 처리한다.
 */
@Component
public class PermissionCacheInvalidationListener {

    private static final Logger log = LoggerFactory.getLogger(PermissionCacheInvalidationListener.class);

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @CacheEvict(cacheNames = CacheConfig.USER_PERMISSIONS_CACHE, allEntries = true)
    public void onRolePermissionsChanged(RolePermissionsChangedEvent event) {
        log.debug("Evicted all user permission caches after role permission change: roleId={}", event.roleId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @CacheEvict(cacheNames = CacheConfig.USER_PERMISSIONS_CACHE, key = "#event.userId()")
    public void onUserRolesChanged(UserRolesChangedEvent event) {
        log.debug("Evicted permission cache after role assignment: userId={}", event.userId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @CacheEvict(cacheNames = CacheConfig.USER_PERMISSIONS_CACHE, key = "#event.userId()")
    public void onUserWithdrawn(UserWithdrawnEvent event) {
        log.debug("Evicted permission cache after withdrawal: userId={}", event.userId());
    }
}
