package one.eone.app.domain.user;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

class UserLockingRepositoryImpl implements UserLockingRepository {

    private final EntityManager entityManager;

    UserLockingRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public User refreshWithPessimisticLock(User user) {
        entityManager.refresh(user, LockModeType.PESSIMISTIC_WRITE);
        return user;
    }
}
