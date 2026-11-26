package one.eone.app.domain.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import one.eone.app.global.common.BaseTimeEntity;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "permissions")
public class Permission extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @SuppressWarnings("NullAway.Init")
    private Long id;

    @Column(name = "code", nullable = false, unique = true, length = 100)
    @SuppressWarnings("NullAway.Init")
    private String code;

    @Column(name = "description", length = 255)
    private @Nullable String description;

    protected Permission() {
    }

    private Permission(String code, @Nullable String description) {
        this.code = code.trim();
        this.description = description;
    }

    public static Permission create(String code, @Nullable String description) {
        return new Permission(code, description);
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public @Nullable String getDescription() {
        return description;
    }
}
