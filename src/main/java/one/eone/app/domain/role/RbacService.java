package one.eone.app.domain.role;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import one.eone.app.domain.audit.SecurityAuditEvent;
import one.eone.app.domain.audit.SecurityAuditEventType;
import one.eone.app.domain.role.RolePermissionRepository.RolePermissionProjection;
import one.eone.app.domain.user.UserSignedUpEvent;
import one.eone.app.global.audit.SecurityAuditorAware;
import one.eone.app.global.config.CacheConfig;
import one.eone.app.global.error.BusinessException;
import one.eone.app.global.security.UserAuthorityResolver;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class RbacService implements UserAuthorityResolver {

    public static final String DEFAULT_USER_ROLE = "ROLE_USER";

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRoleRepository userRoleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final SecurityAuditorAware securityAuditorAware;
    private final ApplicationEventPublisher eventPublisher;

    public RbacService(
            RoleRepository roleRepository,
            PermissionRepository permissionRepository,
            UserRoleRepository userRoleRepository,
            RolePermissionRepository rolePermissionRepository,
            SecurityAuditorAware securityAuditorAware,
            ApplicationEventPublisher eventPublisher
    ) {
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.userRoleRepository = userRoleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.securityAuditorAware = securityAuditorAware;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Cacheable(cacheNames = CacheConfig.USER_PERMISSIONS_CACHE, key = "#userId")
    public Set<String> resolveAuthorities(Long userId) {
        Set<String> merged = new LinkedHashSet<>();
        merged.addAll(userRoleRepository.findRoleCodesByUserId(userId));
        merged.addAll(userRoleRepository.findPermissionCodesByUserId(userId));
        return Set.copyOf(merged);
    }

    public List<RoleDetailResponse> getAllRolesWithPermissions() {
        List<Role> roles = roleRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
        Map<Long, List<String>> permissionsByRole = rolePermissionRepository.findAllRolePermissionCodes().stream()
                .collect(Collectors.groupingBy(
                        RolePermissionProjection::getRoleId,
                        Collectors.mapping(RolePermissionProjection::getPermissionCode, Collectors.toList())
                ));

        return roles.stream()
                .map(role -> new RoleDetailResponse(
                        role.getId(),
                        role.getCode(),
                        role.getName(),
                        role.getDescription(),
                        List.copyOf(permissionsByRole.getOrDefault(role.getId(), List.of()))
                ))
                .toList();
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.USER_PERMISSIONS_CACHE, allEntries = true)
    public RoleDetailResponse updateRolePermissions(Long roleId, Set<String> permissionCodes) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new BusinessException(RoleErrorCode.ROLE_NOT_FOUND));

        Set<String> normalizedCodes = permissionCodes.stream()
                .map(String::trim)
                .collect(Collectors.toSet());

        List<Permission> matchedPermissions = normalizedCodes.isEmpty()
                ? List.of()
                : permissionRepository.findAllByCodeIn(normalizedCodes);

        if (matchedPermissions.size() != normalizedCodes.size()) {
            throw new BusinessException(RoleErrorCode.PERMISSION_NOT_FOUND);
        }

        rolePermissionRepository.deleteAllByRoleId(roleId);

        List<RolePermission> newMappings = new ArrayList<>();
        for (Permission permission : matchedPermissions) {
            newMappings.add(RolePermission.grant(roleId, permission.getId()));
        }
        if (!newMappings.isEmpty()) {
            rolePermissionRepository.saveAllAndFlush(newMappings);
        }

        List<String> sortedCodes = matchedPermissions.stream()
                .map(Permission::getCode)
                .sorted(Comparator.naturalOrder())
                .toList();

        eventPublisher.publishEvent(new SecurityAuditEvent(
                securityAuditorAware.getCurrentAuditor().orElse(null),
                SecurityAuditEventType.ROLE_PERMISSIONS_UPDATED,
                "role:" + role.getCode(),
                null,
                Map.of("roleId", role.getId(), "permissions", sortedCodes)
        ));

        return new RoleDetailResponse(
                role.getId(),
                role.getCode(),
                role.getName(),
                role.getDescription(),
                sortedCodes
        );
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.USER_PERMISSIONS_CACHE, key = "#userId")
    public void assignRoleToUser(Long userId, String roleCode) {
        Role role = roleRepository.findByCode(roleCode)
                .orElseThrow(() -> new BusinessException(RoleErrorCode.ROLE_NOT_FOUND));
        if (!userRoleRepository.existsByUserIdAndRoleId(userId, role.getId())) {
            userRoleRepository.save(UserRole.assign(userId, role.getId()));
        }
    }

    @EventListener
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.USER_PERMISSIONS_CACHE, key = "#event.userId()")
    public void onUserSignedUp(UserSignedUpEvent event) {
        roleRepository.findByCode(DEFAULT_USER_ROLE).ifPresent(role -> {
            if (!userRoleRepository.existsByUserIdAndRoleId(event.userId(), role.getId())) {
                userRoleRepository.save(UserRole.assign(event.userId(), role.getId()));
            }
        });
    }
}
