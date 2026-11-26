package one.eone.app.domain.menu;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import one.eone.app.global.common.ApiResponse;
import one.eone.app.global.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Menu", description = "계층형 메뉴 트리 조회 및 관리자 메뉴 CRUD API (독립 탈착 모듈)")
@RestController
public class MenuController {

    private final MenuService menuService;

    public MenuController(MenuService menuService) {
        this.menuService = menuService;
    }

    @Operation(summary = "내 권한 기준 접근 가능 메뉴 트리 조회")
    @GetMapping("/api/v1/menus/me")
    public ApiResponse<List<MenuTreeResponse>> getMyMenus(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ApiResponse.ok(menuService.getAccessibleMenuTree(currentUser.authorities()));
    }

    @Operation(summary = "신규 메뉴 등록 (메뉴 캐시 무효화)")
    @PreAuthorize("hasAuthority('MENU_MANAGE')")
    @PostMapping("/api/v1/admin/menus")
    public ResponseEntity<ApiResponse<MenuItemResponse>> createMenu(
            @Valid @RequestBody CreateMenuRequest request
    ) {
        MenuItemResponse created = menuService.createMenu(request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created));
    }

    @Operation(summary = "메뉴 정보·순서·상위 메뉴 수정 (메뉴 캐시 무효화)")
    @PreAuthorize("hasAuthority('MENU_MANAGE')")
    @PatchMapping("/api/v1/admin/menus/{menuId}")
    public ApiResponse<MenuItemResponse> updateMenu(
            @PathVariable Long menuId,
            @Valid @RequestBody UpdateMenuRequest request
    ) {
        return ApiResponse.ok(menuService.updateMenu(menuId, request));
    }

    @Operation(summary = "메뉴 삭제 (하위 메뉴 존재 시 예외 처리 및 캐시 무효화)")
    @PreAuthorize("hasAuthority('MENU_MANAGE')")
    @DeleteMapping("/api/v1/admin/menus/{menuId}")
    public ApiResponse<Void> deleteMenu(@PathVariable Long menuId) {
        menuService.deleteMenu(menuId);
        return ApiResponse.ok();
    }
}
