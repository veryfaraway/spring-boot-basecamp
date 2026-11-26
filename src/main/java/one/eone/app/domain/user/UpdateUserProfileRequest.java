package one.eone.app.domain.user;

import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

public record UpdateUserProfileRequest(
        @Nullable
        @Size(min = 2, max = 100, message = "이름은 2자 이상 100자 이하여야 합니다.")
        String name,

        @Nullable
        String currentPassword,

        @Nullable
        @Size(min = 8, max = 72, message = "새 비밀번호는 8자 이상 72자 이하여야 합니다.")
        String newPassword
) {
}
