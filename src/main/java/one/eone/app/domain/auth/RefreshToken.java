package one.eone.app.domain.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

    private static final int MAX_USER_AGENT_LENGTH = 512;
    private static final int MAX_CLIENT_IP_LENGTH = 64;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @SuppressWarnings("NullAway.Init")
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "token_family_id", nullable = false, length = 64)
    @SuppressWarnings("NullAway.Init")
    private String tokenFamilyId;

    @Column(name = "token_hash", nullable = false, unique = true, length = 128)
    @SuppressWarnings("NullAway.Init")
    private String tokenHash;

    @Column(name = "used", nullable = false)
    private boolean used;

    @Column(name = "revoked", nullable = false)
    private boolean revoked;

    @Column(name = "expires_at", nullable = false)
    @SuppressWarnings("NullAway.Init")
    private Instant expiresAt;

    @Column(name = "user_agent", length = MAX_USER_AGENT_LENGTH)
    private @Nullable String userAgent;

    @Column(name = "client_ip", length = MAX_CLIENT_IP_LENGTH)
    private @Nullable String clientIp;

    @Column(name = "created_at", nullable = false, updatable = false)
    @SuppressWarnings("NullAway.Init")
    private Instant createdAt;

    protected RefreshToken() {
    }

    private RefreshToken(
            Long userId,
            String tokenFamilyId,
            String tokenHash,
            Instant expiresAt,
            @Nullable String userAgent,
            @Nullable String clientIp,
            Instant createdAt
    ) {
        this.userId = userId;
        this.tokenFamilyId = tokenFamilyId;
        this.tokenHash = tokenHash;
        this.used = false;
        this.revoked = false;
        this.expiresAt = expiresAt;
        this.userAgent = truncate(userAgent, MAX_USER_AGENT_LENGTH);
        this.clientIp = truncate(clientIp, MAX_CLIENT_IP_LENGTH);
        this.createdAt = createdAt;
    }

    public static RefreshToken issue(
            Long userId,
            String tokenFamilyId,
            String tokenHash,
            Instant expiresAt,
            @Nullable String userAgent,
            @Nullable String clientIp,
            Instant now
    ) {
        return new RefreshToken(userId, tokenFamilyId, tokenHash, expiresAt, userAgent, clientIp, now);
    }

    public void markUsed() {
        this.used = true;
    }

    public void revoke() {
        this.revoked = true;
    }

    public boolean isExpired(Instant now) {
        return !this.expiresAt.isAfter(now);
    }

    private static @Nullable String truncate(@Nullable String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getTokenFamilyId() {
        return tokenFamilyId;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public boolean isUsed() {
        return used;
    }

    public boolean isRevoked() {
        return revoked;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public @Nullable String getUserAgent() {
        return userAgent;
    }

    public @Nullable String getClientIp() {
        return clientIp;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
