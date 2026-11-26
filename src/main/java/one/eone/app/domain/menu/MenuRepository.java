package one.eone.app.domain.menu;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MenuRepository extends JpaRepository<Menu, Long> {

    boolean existsByCode(String code);

    boolean existsByParentId(Long parentId);

    List<Menu> findAllByVisibleTrueOrderBySortOrderAscIdAsc();
}
