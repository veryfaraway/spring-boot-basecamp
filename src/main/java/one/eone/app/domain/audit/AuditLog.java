package one.eone.app.domain.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @SuppressWarnings("NullAway.Init")
    private Long id;

    @Column(name = "actor_id")
    private @Nullable Long actorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 100)
    @SuppressWarnings("NullAway.Init")
    private SecurityAuditEventType eventType;

    @Column(name = "target_resource", length = 255)
    private @Nullable String targetResource;

    @Column(name = "client_ip", length = 64)
    private @Nullable String clientIp;

    @Column(name = "detail_json", columnDefinition = "TEXT")
    private @Nullable String detailJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    @SuppressWarnings("NullAway.Init")
    private Instant createdAt;

    protected AuditLog() {
    }

    private AuditLog(
            @Nullable Long actorId,
            SecurityAuditEventType eventType,
            @Nullable String targetResource,
            @Nullable String clientIp,
            @Nullable String detailJson,
            Instant createdAt
    ) {
        this.actorId = actorId;
        this.eventType = eventType;
        this.targetResource = targetResource;
        this.clientIp = clientIp;
        this.detailJson = detailJson;
        this.createdAt = createdAt;
    }

    public static AuditLog record(
            @Nullable Long actorId,
            SecurityAuditEventType eventType,
            @Nullable String targetResource,
            @Nullable String clientIp,
            @Nullable String detailJson
    ) {
        return new AuditLog(actorId, eventType, targetResource, clientIp, detailJson, Instant.now());
    }

    public Long getId() {
        return id;
    }

    public @Nullable Long getActorId() {
        return actorId;
    }

    public SecurityAuditEventType getEventType() {
        return eventType;
    }

    public @Nullable String getTargetResource() {
        return targetResource;
    }

    public @Nullable String getClientIp() {
        return clientIp;
    }

    public @Nullable String getDetailJson() {
        return detailJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
