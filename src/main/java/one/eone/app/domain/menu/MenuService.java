package one.eone.app.domain.menu;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import one.eone.app.global.error.BusinessException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class MenuService {

    private static final Comparator<CachedMenuItem> MENU_ORDER =
            Comparator.comparingInt(CachedMenuItem::sortOrder).thenComparingLong(CachedMenuItem::id);

    private final MenuRepository menuRepository;
    private final MenuCacheStore menuCacheStore;

    public MenuService(MenuRepository menuRepository, MenuCacheStore menuCacheStore) {
        this.menuRepository = menuRepository;
        this.menuCacheStore = menuCacheStore;
    }

    public List<MenuTreeResponse> getAccessibleMenuTree(Set<String> userAuthorities) {
        List<CachedMenuItem> flatMenus = menuCacheStore.getVisibleMenus();
        return assembleAuthorizedTree(flatMenus, userAuthorities);
    }

    static List<MenuTreeResponse> assembleAuthorizedTree(
            List<CachedMenuItem> flatMenus,
            Set<String> userAuthorities
    ) {
        Map<@Nullable Long, List<CachedMenuItem>> childrenByParent = new HashMap<>();
        for (CachedMenuItem item : flatMenus) {
            childrenByParent.computeIfAbsent(item.parentId(), k -> new ArrayList<>()).add(item);
        }
        for (List<CachedMenuItem> siblings : childrenByParent.values()) {
            siblings.sort(MENU_ORDER);
        }

        List<CachedMenuItem> roots = childrenByParent.getOrDefault(null, List.of());
        return buildSubtree(roots, childrenByParent, userAuthorities, new HashSet<>());
    }

    private static List<MenuTreeResponse> buildSubtree(
            List<CachedMenuItem> nodes,
            Map<@Nullable Long, List<CachedMenuItem>> childrenByParent,
            Set<String> userAuthorities,
            Set<Long> visitedIds
    ) {
        List<MenuTreeResponse> result = new ArrayList<>();
        for (CachedMenuItem node : nodes) {
            if (!visitedIds.add(node.id())) {
                continue;
            }
            if (node.requiredPermission() != null && !userAuthorities.contains(node.requiredPermission())) {
                continue;
            }

            List<CachedMenuItem> rawChildren = childrenByParent.getOrDefault(node.id(), List.of());
            List<MenuTreeResponse> filteredChildren = rawChildren.isEmpty()
                    ? List.of()
                    : buildSubtree(rawChildren, childrenByParent, userAuthorities, visitedIds);

            // Pure group folder (path == null) with all children filtered out should not appear empty
            if (node.path() == null && !rawChildren.isEmpty() && filteredChildren.isEmpty()) {
                continue;
            }

            result.add(new MenuTreeResponse(
                    node.id(),
                    node.code(),
                    node.name(),
                    node.path(),
                    node.icon(),
                    node.sortOrder(),
                    List.copyOf(filteredChildren)
            ));
        }
        return result;
    }

    @Transactional
    public MenuItemResponse createMenu(CreateMenuRequest request) {
        String normalizedCode = request.code().trim();
        if (menuRepository.existsByCode(normalizedCode)) {
            throw new BusinessException(MenuErrorCode.DUPLICATE_MENU_CODE);
        }
        validateParentExists(request.parentId());

        boolean visible = request.visible() == null || request.visible();
        Menu menu = Menu.create(
                request.parentId(),
                normalizedCode,
                request.name(),
                request.path(),
                request.icon(),
                request.sortOrder(),
                request.requiredPermission(),
                visible
        );

        try {
            Menu saved = menuRepository.saveAndFlush(menu);
            menuCacheStore.evictMenuCache();
            return MenuItemResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(MenuErrorCode.DUPLICATE_MENU_CODE);
        }
    }

    @Transactional
    public MenuItemResponse updateMenu(Long menuId, UpdateMenuRequest request) {
        Menu menu = findMenuOrThrow(menuId);
        validateHierarchyOnUpdate(menuId, request.parentId());

        menu.update(
                request.parentId(),
                request.name(),
                request.path(),
                request.icon(),
                request.sortOrder(),
                request.requiredPermission(),
                request.visible()
        );
        menuRepository.flush();
        menuCacheStore.evictMenuCache();
        return MenuItemResponse.from(menu);
    }

    @Transactional
    public void deleteMenu(Long menuId) {
        Menu menu = findMenuOrThrow(menuId);
        if (menuRepository.existsByParentId(menuId)) {
            throw new BusinessException(MenuErrorCode.MENU_HAS_CHILDREN);
        }
        menuRepository.delete(menu);
        menuRepository.flush();
        menuCacheStore.evictMenuCache();
    }

    private void validateParentExists(@Nullable Long parentId) {
        if (parentId != null && !menuRepository.existsById(parentId)) {
            throw new BusinessException(MenuErrorCode.MENU_NOT_FOUND, "상위 메뉴를 찾을 수 없습니다.");
        }
    }

    private void validateHierarchyOnUpdate(Long menuId, @Nullable Long targetParentId) {
        if (targetParentId == null) {
            return;
        }
        if (menuId.equals(targetParentId)) {
            throw new BusinessException(MenuErrorCode.INVALID_MENU_HIERARCHY);
        }

        Map<Long, @Nullable Long> parentMap = new HashMap<>();
        for (Menu item : menuRepository.findAll()) {
            parentMap.put(item.getId(), item.getParentId());
        }
        if (!parentMap.containsKey(targetParentId)) {
            throw new BusinessException(MenuErrorCode.MENU_NOT_FOUND, "상위 메뉴를 찾을 수 없습니다.");
        }

        Long cursor = targetParentId;
        Set<Long> visited = new HashSet<>();
        while (cursor != null) {
            if (cursor.equals(menuId) || !visited.add(cursor)) {
                throw new BusinessException(MenuErrorCode.INVALID_MENU_HIERARCHY);
            }
            cursor = parentMap.get(cursor);
        }
    }

    private Menu findMenuOrThrow(Long menuId) {
        return menuRepository.findById(menuId)
                .orElseThrow(() -> new BusinessException(MenuErrorCode.MENU_NOT_FOUND));
    }
}
