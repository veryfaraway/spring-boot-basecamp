package one.eone.app.global.common;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.LastModifiedBy;

@MappedSuperclass
public abstract class BaseEntity extends BaseTimeEntity {

    @CreatedBy
    @Column(name = "created_by", updatable = false)
    private @Nullable Long createdBy;

    @LastModifiedBy
    @Column(name = "updated_by")
    private @Nullable Long updatedBy;

    protected BaseEntity() {
    }

    public @Nullable Long getCreatedBy() {
        return createdBy;
    }

    public @Nullable Long getUpdatedBy() {
        return updatedBy;
    }
}
