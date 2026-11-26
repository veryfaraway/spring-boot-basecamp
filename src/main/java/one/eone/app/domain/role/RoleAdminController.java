package one.eone.app.domain.role;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import one.eone.app.global.common.ApiResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Role Admin", description = "역할(Role) 및 권한(Permission) 매핑 관리 API")
@RestController
@RequestMapping("/api/v1/admin/roles")
public class RoleAdminController {

    private final RbacService rbacService;

    public RoleAdminController(RbacService rbacService) {
        this.rbacService = rbacService;
    }

    @Operation(summary = "전체 역할 및 보유 권한 목록 조회")
    @PreAuthorize("hasAuthority('ROLE_READ')")
    @GetMapping
    public ApiResponse<List<RoleDetailResponse>> getRoles() {
        return ApiResponse.ok(rbacService.getAllRolesWithPermissions());
    }

    @Operation(summary = "역할별 권한 일괄 수정 (권한 캐시 즉시 무효화)")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    @PutMapping("/{roleId}/permissions")
    public ApiResponse<RoleDetailResponse> updateRolePermissions(
            @PathVariable Long roleId,
            @Valid @RequestBody UpdateRolePermissionsRequest request
    ) {
        return ApiResponse.ok(rbacService.updateRolePermissions(roleId, request.permissionCodes()));
    }
}
