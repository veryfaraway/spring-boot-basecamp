package one.eone.app.domain.menu;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record MenuTreeResponse(
        Long id,
        String code,
        String name,
        @Nullable String path,
        @Nullable String icon,
        int sortOrder,
        List<MenuTreeResponse> children
) {
}
