package one.eone.app.domain.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class SecurityAuditEventListener {

    private static final Logger log = LoggerFactory.getLogger(SecurityAuditEventListener.class);

    private final AuditLogRepository auditLogRepository;
    private final JsonMapper jsonMapper;

    public SecurityAuditEventListener(AuditLogRepository auditLogRepository, JsonMapper jsonMapper) {
        this.auditLogRepository = auditLogRepository;
        this.jsonMapper = jsonMapper;
    }

    @EventListener
    @Transactional
    public void onSecurityAuditEvent(SecurityAuditEvent event) {
        String detailJson = serializeDetails(event);
        AuditLog auditLog = AuditLog.record(
                event.actorId(),
                event.eventType(),
                event.targetResource(),
                event.clientIp(),
                detailJson
        );
        auditLogRepository.save(auditLog);
    }

    private String serializeDetails(SecurityAuditEvent event) {
        if (event.details().isEmpty()) {
            return "{}";
        }
        try {
            return jsonMapper.writeValueAsString(event.details());
        } catch (JacksonException ex) {
            log.warn("Failed to serialize audit log details for eventType={}", event.eventType(), ex);
            return "{}";
        }
    }
}
