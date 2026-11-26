package one.eone.app.domain.role;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRoleRepository extends JpaRepository<UserRole, Long> {

    boolean existsByUserIdAndRoleId(Long userId, Long roleId);

    @Query("""
            SELECT r.code
            FROM UserRole ur
            JOIN Role r ON r.id = ur.roleId
            WHERE ur.userId = :userId
            """)
    List<String> findRoleCodesByUserId(@Param("userId") Long userId);

    @Query("""
            SELECT DISTINCT p.code
            FROM UserRole ur
            JOIN RolePermission rp ON rp.roleId = ur.roleId
            JOIN Permission p ON p.id = rp.permissionId
            WHERE ur.userId = :userId
            """)
    List<String> findPermissionCodesByUserId(@Param("userId") Long userId);
}
