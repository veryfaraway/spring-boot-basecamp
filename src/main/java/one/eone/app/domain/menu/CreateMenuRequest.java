package one.eone.app.domain.menu;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

public record CreateMenuRequest(
        @Nullable Long parentId,

        @NotBlank(message = "메뉴 코드는 필수입니다.")
        @Size(max = 100, message = "메뉴 코드는 100자 이하여야 합니다.")
        String code,

        @NotBlank(message = "메뉴 이름은 필수입니다.")
        @Size(max = 100, message = "메뉴 이름은 100자 이하여야 합니다.")
        String name,

        @Nullable
        @Size(max = 255, message = "메뉴 경로는 255자 이하여야 합니다.")
        String path,

        @Nullable
        @Size(max = 100, message = "아이콘 이름은 100자 이하여야 합니다.")
        String icon,

        int sortOrder,

        @Nullable
        @Size(max = 100, message = "필요 권한 코드는 100자 이하여야 합니다.")
        String requiredPermission,

        @Nullable Boolean visible
) {
}
