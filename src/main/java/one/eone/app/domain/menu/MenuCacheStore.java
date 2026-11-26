package one.eone.app.domain.menu;

import java.util.List;
import one.eone.app.global.config.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Transactional(readOnly = true)
public class MenuCacheStore {

    public static final String ALL_VISIBLE_KEY = "'ALL_VISIBLE'";

    private final MenuRepository menuRepository;

    public MenuCacheStore(MenuRepository menuRepository) {
        this.menuRepository = menuRepository;
    }

    @Cacheable(cacheNames = CacheConfig.ACTIVE_MENUS_CACHE, key = ALL_VISIBLE_KEY)
    public List<CachedMenuItem> getVisibleMenus() {
        return menuRepository.findAllByVisibleTrueOrderBySortOrderAscIdAsc().stream()
                .map(CachedMenuItem::from)
                .toList();
    }

    @CacheEvict(cacheNames = CacheConfig.ACTIVE_MENUS_CACHE, allEntries = true)
    public void evictMenuCache() {
        // Evicts activeMenus cache via Spring Cache AOP
    }
}
