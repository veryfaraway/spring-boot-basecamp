package one.eone.app.domain.menu;

import org.jspecify.annotations.Nullable;

public record MenuItemResponse(
        Long id,
        @Nullable Long parentId,
        String code,
        String name,
        @Nullable String path,
        @Nullable String icon,
        int sortOrder,
        @Nullable String requiredPermission,
        boolean visible
) {

    public static MenuItemResponse from(Menu menu) {
        return new MenuItemResponse(
                menu.getId(),
                menu.getParentId(),
                menu.getCode(),
                menu.getName(),
                menu.getPath(),
                menu.getIcon(),
                menu.getSortOrder(),
                menu.getRequiredPermission(),
                menu.isVisible()
        );
    }
}
