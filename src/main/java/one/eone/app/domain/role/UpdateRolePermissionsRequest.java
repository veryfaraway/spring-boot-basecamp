package one.eone.app.domain.role;

import jakarta.validation.constraints.NotNull;
import java.util.Set;

public record UpdateRolePermissionsRequest(
        @NotNull(message = "권한 목록은 null일 수 없습니다.")
        Set<String> permissionCodes
) {
}
