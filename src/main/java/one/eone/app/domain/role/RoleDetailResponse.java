package one.eone.app.domain.role;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record RoleDetailResponse(
        Long roleId,
        String code,
        String name,
        @Nullable String description,
        List<String> permissions
) {
}
