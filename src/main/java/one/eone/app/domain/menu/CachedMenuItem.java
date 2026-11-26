package one.eone.app.domain.menu;

import org.jspecify.annotations.Nullable;

public record CachedMenuItem(
        Long id,
        @Nullable Long parentId,
        String code,
        String name,
        @Nullable String path,
        @Nullable String icon,
        int sortOrder,
        @Nullable String requiredPermission
) {

    public static CachedMenuItem from(Menu menu) {
        return new CachedMenuItem(
                menu.getId(),
                menu.getParentId(),
                menu.getCode(),
                menu.getName(),
                menu.getPath(),
                menu.getIcon(),
                menu.getSortOrder(),
                menu.getRequiredPermission()
        );
    }
}
