package one.eone.app.domain.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import one.eone.app.global.common.BaseTimeEntity;
import one.eone.app.global.error.BusinessException;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "users")
public class User extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @SuppressWarnings("NullAway.Init")
    private Long id;

    @Column(name = "email", nullable = false, length = 255)
    @SuppressWarnings("NullAway.Init")
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    @SuppressWarnings("NullAway.Init")
    private String passwordHash;

    @Column(name = "name", nullable = false, length = 100)
    @SuppressWarnings("NullAway.Init")
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    @SuppressWarnings("NullAway.Init")
    private UserStatus status;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    @Column(name = "locked_until")
    private @Nullable Instant lockedUntil;

    @Column(name = "deleted_at")
    private @Nullable Instant deletedAt;

    protected User() {
    }

    private User(String email, String passwordHash, String name) {
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.name = name.trim();
        this.status = UserStatus.ACTIVE;
        this.failedLoginAttempts = 0;
    }

    public static User create(String email, String passwordHash, String name) {
        return new User(email, passwordHash, name);
    }

    public static String normalizeEmail(String rawEmail) {
        return rawEmail.trim().toLowerCase(Locale.ROOT);
    }

    public void activate() {
        ensureNotWithdrawn();
        this.status = UserStatus.ACTIVE;
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
    }

    public void changeName(String newName) {
        ensureNotWithdrawn();
        this.name = newName.trim();
    }

    public void changePassword(String newPasswordHash) {
        ensureNotWithdrawn();
        this.passwordHash = newPasswordHash;
    }

    public void lockTemporarily(Duration lockDuration, Instant now) {
        ensureNotWithdrawn();
        this.status = UserStatus.LOCKED;
        this.lockedUntil = now.plus(lockDuration);
    }

    public boolean recordLoginFailure(int maxAttempts, Duration lockDuration, Instant now) {
        ensureNotWithdrawn();
        if (this.status == UserStatus.LOCKED && this.lockedUntil != null && !this.lockedUntil.isAfter(now)) {
            this.status = UserStatus.ACTIVE;
            this.failedLoginAttempts = 0;
            this.lockedUntil = null;
        }
        this.failedLoginAttempts++;
        if (this.failedLoginAttempts >= maxAttempts) {
            lockTemporarily(lockDuration, now);
            return true;
        }
        return false;
    }

    public void recordLoginSuccess() {
        ensureNotWithdrawn();
        this.status = UserStatus.ACTIVE;
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
    }

    public boolean isCurrentlyLocked(Instant now) {
        return this.status == UserStatus.LOCKED
                && this.lockedUntil != null
                && this.lockedUntil.isAfter(now);
    }

    public void withdraw(Instant now) {
        ensureNotWithdrawn();
        this.status = UserStatus.WITHDRAWN;
        this.deletedAt = now;
        this.lockedUntil = null;
    }

    private void ensureNotWithdrawn() {
        if (this.status == UserStatus.WITHDRAWN || this.deletedAt != null) {
            throw new BusinessException(UserErrorCode.USER_ALREADY_WITHDRAWN);
        }
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getName() {
        return name;
    }

    public UserStatus getStatus() {
        return status;
    }

    public int getFailedLoginAttempts() {
        return failedLoginAttempts;
    }

    public @Nullable Instant getLockedUntil() {
        return lockedUntil;
    }

    public @Nullable Instant getDeletedAt() {
        return deletedAt;
    }
}
