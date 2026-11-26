package one.eone.app.domain.role;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RolePermissionRepository extends JpaRepository<RolePermission, Long> {

    @Query("""
            SELECT rp.roleId AS roleId, p.code AS permissionCode
            FROM RolePermission rp
            JOIN Permission p ON p.id = rp.permissionId
            ORDER BY p.code ASC
            """)
    List<RolePermissionProjection> findAllRolePermissionCodes();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM RolePermission rp WHERE rp.roleId = :roleId")
    void deleteAllByRoleId(@Param("roleId") Long roleId);

    interface RolePermissionProjection {
        Long getRoleId();

        String getPermissionCode();
    }
}
