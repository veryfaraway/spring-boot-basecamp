package one.eone.app.domain.menu;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MenuTreeUnitTest {

    @Test
    @DisplayName("플랫 메뉴 리스트를 O(N)으로 정렬 조립하고 보유 권한이 없는 메뉴와 빈 그룹 폴더를 함께 제거한다")
    void assemblesSortedTreeAndPrunesUnauthorizedNodesAndEmptyFolders() {
        List<CachedMenuItem> flatMenus = List.of(
                new CachedMenuItem(1L, null, "DASHBOARD", "대시보드", "/dashboard", "home", 1, null),
                new CachedMenuItem(2L, null, "ADMIN_GROUP", "시스템 관리", null, "shield", 10, null),
                new CachedMenuItem(3L, 2L, "ADMIN_MENUS", "메뉴 관리", "/admin/menus", "tree", 2, "MENU_MANAGE"),
                new CachedMenuItem(4L, 2L, "ADMIN_ROLES", "권한 관리", "/admin/roles", "key", 1, "ROLE_READ")
        );

        // 1. 일반 사용자(USER_READ만 보유): 하위 권한이 하나도 없으므로 빈 ADMIN_GROUP 폴더까지 자동 제거됨
        List<MenuTreeResponse> userTree = MenuService.assembleAuthorizedTree(flatMenus, Set.of("USER_READ"));
        assertThat(userTree).extracting(MenuTreeResponse::code).containsExactly("DASHBOARD");

        // 2. ROLE_READ만 보유한 운영자: ADMIN_GROUP 하위에 ADMIN_ROLES만 노출
        List<MenuTreeResponse> operatorTree = MenuService.assembleAuthorizedTree(flatMenus, Set.of("ROLE_READ"));
        assertThat(operatorTree).extracting(MenuTreeResponse::code).containsExactly("DASHBOARD", "ADMIN_GROUP");
        assertThat(operatorTree.get(1).children())
                .extracting(MenuTreeResponse::code)
                .containsExactly("ADMIN_ROLES");

        // 3. ROLE_READ + MENU_MANAGE 보유 관리자: sortOrder 순서(1 -> 2)대로 정렬되어 모두 노출
        List<MenuTreeResponse> adminTree = MenuService.assembleAuthorizedTree(
                flatMenus,
                Set.of("ROLE_READ", "MENU_MANAGE")
        );
        assertThat(adminTree.get(1).children())
                .extracting(MenuTreeResponse::code)
                .containsExactly("ADMIN_ROLES", "ADMIN_MENUS");
    }
}
