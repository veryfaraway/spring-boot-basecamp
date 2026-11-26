package one.eone.app.domain.audit;

import java.util.Map;
import org.jspecify.annotations.Nullable;

public record SecurityAuditEvent(
        @Nullable Long actorId,
        SecurityAuditEventType eventType,
        @Nullable String targetResource,
        @Nullable String clientIp,
        Map<String, Object> details
) {

    public SecurityAuditEvent {
        details = Map.copyOf(details);
    }
}
