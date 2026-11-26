package one.eone.app.global.audit;

import java.util.Optional;
import java.util.function.Supplier;
import one.eone.app.global.security.AuthenticatedUser;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.AuditorAware;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component("securityAuditorAware")
public class SecurityAuditorAware implements AuditorAware<Long> {

    private static final ThreadLocal<@Nullable Long> SCOPED_AUDITOR = new ThreadLocal<>();

    @Override
    public Optional<Long> getCurrentAuditor() {
        Long scoped = SCOPED_AUDITOR.get();
        if (scoped != null) {
            return Optional.of(scoped);
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            return Optional.of(user.userId());
        }
        return Optional.empty();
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
