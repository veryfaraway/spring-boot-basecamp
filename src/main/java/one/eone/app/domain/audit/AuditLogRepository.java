package one.eone.app.domain.audit;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    List<AuditLog> findAllByOrderByIdAsc();

    List<AuditLog> findAllByEventTypeOrderByIdAsc(SecurityAuditEventType eventType);
}
