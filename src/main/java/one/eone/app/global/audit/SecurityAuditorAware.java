package one.eone.app.global.audit;

import java.util.Optional;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.AuditorAware;
import org.springframework.stereotype.Component;

@Component("securityAuditorAware")
public class SecurityAuditorAware implements AuditorAware<Long> {

    private static final ThreadLocal<@Nullable Long> SCOPED_AUDITOR = new ThreadLocal<>();

    @Override
    public Optional<Long> getCurrentAuditor() {
        return Optional.ofNullable(SCOPED_AUDITOR.get());
    }

    public static <T> T callWithAuditor(Long actorId, Supplier<T> action) {
        Long previous = SCOPED_AUDITOR.get();
        SCOPED_AUDITOR.set(actorId);
        try {
            return action.get();
        } finally {
            restore(previous);
        }
    }

    public static void runWithAuditor(Long actorId, Runnable action) {
        Long previous = SCOPED_AUDITOR.get();
        SCOPED_AUDITOR.set(actorId);
        try {
            action.run();
        } finally {
            restore(previous);
        }
    }

    private static void restore(@Nullable Long previous) {
        if (previous == null) {
            SCOPED_AUDITOR.remove();
        } else {
            SCOPED_AUDITOR.set(previous);
        }
    }
}
