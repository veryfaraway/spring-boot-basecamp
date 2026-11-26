package one.eone.app.domain.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import one.eone.app.global.common.BaseEntity;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "roles")
public class Role extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @SuppressWarnings("NullAway.Init")
    private Long id;

    @Column(name = "code", nullable = false, unique = true, length = 50)
    @SuppressWarnings("NullAway.Init")
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    @SuppressWarnings("NullAway.Init")
    private String name;

    @Column(name = "description", length = 255)
    private @Nullable String description;

    protected Role() {
    }

    private Role(String code, String name, @Nullable String description) {
        this.code = code.trim();
        this.name = name.trim();
        this.description = description;
    }

    public static Role create(String code, String name, @Nullable String description) {
        return new Role(code, name, description);
    }

    public void rename(String newName) {
        this.name = newName.trim();
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public @Nullable String getDescription() {
        return description;
    }
}
