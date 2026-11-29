package one.eone.app.domain.role;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import one.eone.app.domain.audit.SecurityAuditEvent;
import one.eone.app.domain.audit.SecurityAuditEventType;
import one.eone.app.domain.role.RolePermissionRepository.RolePermissionProjection;
import one.eone.app.domain.user.UserRepository;
import one.eone.app.domain.user.UserSignedUpEvent;
import one.eone.app.global.audit.SecurityAuditorAware;
import one.eone.app.global.config.CacheConfig;
import one.eone.app.global.error.BusinessException;
import one.eone.app.global.security.UserAuthorityResolver;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * RBAC 조회·변경 서비스.
 *
 * <p>권한 캐시 무효화는 이 클래스에서 {@code @CacheEvict}로 직접 하지 않고, 변경 이벤트를 발행한 뒤
 * {@link PermissionCacheInvalidationListener}가 <strong>트랜잭션 커밋 이후</strong>에 수행한다.
 * 커밋 전에 캐시를 비우면, 그 사이 다른 요청이 아직 커밋되지 않은(= 옛) 권한을 다시 캐시에 적재하는
 * 경쟁 조건이 생기기 때문이다.
 */
@Service
@Transactional(readOnly = true)
public class RbacService implements UserAuthorityResolver {

    public static final String DEFAULT_USER_ROLE = "ROLE_USER";

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRoleRepository userRoleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final UserRepository userRepository;
    private final SecurityAuditorAware securityAuditorAware;
    private final ApplicationEventPublisher eventPublisher;

    public RbacService(
            RoleRepository roleRepository,
            PermissionRepository permissionRepository,
            UserRoleRepository userRoleRepository,
            RolePermissionRepository rolePermissionRepository,
            UserRepository userRepository,
            SecurityAuditorAware securityAuditorAware,
            ApplicationEventPublisher eventPublisher
    ) {
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.userRoleRepository = userRoleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.userRepository = userRepository;
        this.securityAuditorAware = securityAuditorAware;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 활성 사용자면 역할·권한 코드 집합을, 탈퇴/삭제된 사용자면 {@link Optional#empty()}를 반환한다.
     * Spring Cache는 {@code Optional}을 자동으로 벗겨 저장하므로 비활성 사용자는 {@code null}로 캐시된다.
     */
    @Override
    @Cacheable(cacheNames = CacheConfig.USER_PERMISSIONS_CACHE, key = "#userId")
    public Optional<Set<String>> resolveAuthorities(Long userId) {
        if (!userRepository.existsByIdAndDeletedAtIsNull(userId)) {
            return Optional.empty();
        }
        Set<String> merged = new LinkedHashSet<>();
        merged.addAll(userRoleRepository.findRoleCodesByUserId(userId));
        merged.addAll(userRoleRepository.findPermissionCodesByUserId(userId));
        return Optional.of(Set.copyOf(merged));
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

        eventPublisher.publishEvent(new RolePermissionsChangedEvent(role.getId()));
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
    public void assignRoleToUser(Long userId, String roleCode) {
        Role role = roleRepository.findByCode(roleCode)
                .orElseThrow(() -> new BusinessException(RoleErrorCode.ROLE_NOT_FOUND));
        if (!userRoleRepository.existsByUserIdAndRoleId(userId, role.getId())) {
            userRoleRepository.save(UserRole.assign(userId, role.getId()));
            eventPublisher.publishEvent(new UserRolesChangedEvent(userId));
        }
    }

    @EventListener
    @Transactional
    public void onUserSignedUp(UserSignedUpEvent event) {
        roleRepository.findByCode(DEFAULT_USER_ROLE).ifPresent(role -> {
            if (!userRoleRepository.existsByUserIdAndRoleId(event.userId(), role.getId())) {
                userRoleRepository.save(UserRole.assign(event.userId(), role.getId()));
                eventPublisher.publishEvent(new UserRolesChangedEvent(event.userId()));
            }
        });
    }
}
