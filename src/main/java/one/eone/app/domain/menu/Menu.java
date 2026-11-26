package one.eone.app.domain.menu;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import one.eone.app.global.common.BaseEntity;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "menus")
public class Menu extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @SuppressWarnings("NullAway.Init")
    private Long id;

    @Column(name = "parent_id")
    private @Nullable Long parentId;

    @Column(name = "code", nullable = false, unique = true, length = 100)
    @SuppressWarnings("NullAway.Init")
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    @SuppressWarnings("NullAway.Init")
    private String name;

    @Column(name = "path", length = 255)
    private @Nullable String path;

    @Column(name = "icon", length = 100)
    private @Nullable String icon;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "required_permission", length = 100)
    private @Nullable String requiredPermission;

    @Column(name = "visible", nullable = false)
    private boolean visible;

    protected Menu() {
    }

    private Menu(
            @Nullable Long parentId,
            String code,
            String name,
            @Nullable String path,
            @Nullable String icon,
            int sortOrder,
            @Nullable String requiredPermission,
            boolean visible
    ) {
        this.parentId = parentId;
        this.code = code.trim();
        this.name = name.trim();
        this.path = normalizeNullable(path);
        this.icon = normalizeNullable(icon);
        this.sortOrder = sortOrder;
        this.requiredPermission = normalizeNullable(requiredPermission);
        this.visible = visible;
    }

    public static Menu create(
            @Nullable Long parentId,
            String code,
            String name,
            @Nullable String path,
            @Nullable String icon,
            int sortOrder,
            @Nullable String requiredPermission,
            boolean visible
    ) {
        return new Menu(parentId, code, name, path, icon, sortOrder, requiredPermission, visible);
    }

    public void update(
            @Nullable Long parentId,
            String name,
            @Nullable String path,
            @Nullable String icon,
            int sortOrder,
            @Nullable String requiredPermission,
            boolean visible
    ) {
        this.parentId = parentId;
        this.name = name.trim();
        this.path = normalizeNullable(path);
        this.icon = normalizeNullable(icon);
        this.sortOrder = sortOrder;
        this.requiredPermission = normalizeNullable(requiredPermission);
        this.visible = visible;
    }

    private static @Nullable String normalizeNullable(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public Long getId() {
        return id;
    }

    public @Nullable Long getParentId() {
        return parentId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public @Nullable String getPath() {
        return path;
    }

    public @Nullable String getIcon() {
        return icon;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public @Nullable String getRequiredPermission() {
        return requiredPermission;
    }

    public boolean isVisible() {
        return visible;
    }
}
