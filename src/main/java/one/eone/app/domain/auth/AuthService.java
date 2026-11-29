package one.eone.app.domain.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import one.eone.app.domain.audit.SecurityAuditEvent;
import one.eone.app.domain.audit.SecurityAuditEventType;
import one.eone.app.domain.user.User;
import one.eone.app.domain.user.UserPasswordChangedEvent;
import one.eone.app.domain.user.UserRepository;
import one.eone.app.domain.user.UserWithdrawnEvent;
import one.eone.app.global.error.BusinessException;
import one.eone.app.global.security.JwtTokenProvider;
import one.eone.app.global.security.SecurityErrorCode;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@Transactional(readOnly = true)
public class AuthService {

    public static final int MAX_FAILED_LOGIN_ATTEMPTS = 5;
    public static final Duration ACCOUNT_LOCK_DURATION = Duration.ofMinutes(15);

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final ApplicationEventPublisher eventPublisher;

    public AuthService(
            AuthenticationManager authenticationManager,
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            JwtTokenProvider jwtTokenProvider,
            ApplicationEventPublisher eventPublisher
    ) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.jwtTokenProvider = jwtTokenProvider;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public TokenResponse login(LoginRequest request, ClientRequestMetadata metadata) {
        String normalizedEmail = User.normalizeEmail(request.email());
        Instant now = Instant.now();

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
            );
        } catch (LockedException ex) {
            User lockedUser = userRepository.findByEmailAndDeletedAtIsNull(normalizedEmail).orElse(null);
            eventPublisher.publishEvent(new SecurityAuditEvent(
                    lockedUser != null ? lockedUser.getId() : null,
                    SecurityAuditEventType.LOGIN_FAILED,
                    "email:" + normalizedEmail,
                    metadata.clientIp(),
                    Map.of("reason", "ACCOUNT_ALREADY_LOCKED")
            ));
            throw new BusinessException(AuthErrorCode.ACCOUNT_LOCKED);
        } catch (BadCredentialsException ex) {
            handleFailedCredentials(normalizedEmail, metadata, now);
            throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
        } catch (AuthenticationException ex) {
            eventPublisher.publishEvent(new SecurityAuditEvent(
                    null,
                    SecurityAuditEventType.LOGIN_FAILED,
                    "email:" + normalizedEmail,
                    metadata.clientIp(),
                    Map.of("reason", ex.getClass().getSimpleName())
            ));
            throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
        }

        if (!(authentication.getPrincipal() instanceof CustomUserDetails principal)) {
            throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
        }

        User user = userRepository.findByIdAndDeletedAtIsNull(principal.userId())
                .orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));
        if (user.isCurrentlyLocked(now)) {
            throw new BusinessException(AuthErrorCode.ACCOUNT_LOCKED);
        }
        user.recordLoginSuccess();

        eventPublisher.publishEvent(new SecurityAuditEvent(
                user.getId(),
                SecurityAuditEventType.LOGIN_SUCCESS,
                "user:" + user.getId(),
                metadata.clientIp(),
                Map.of("email", user.getEmail())
        ));

        String tokenFamilyId = UUID.randomUUID().toString();
        return issueAndPersistTokenPair(user, tokenFamilyId, metadata, now);
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public TokenResponse refresh(@Nullable String rawRefreshToken, ClientRequestMetadata metadata) {
        if (!StringUtils.hasText(rawRefreshToken)) {
            throw new BusinessException(SecurityErrorCode.INVALID_TOKEN);
        }

        String tokenHash = jwtTokenProvider.hashRefreshToken(rawRefreshToken);
        RefreshToken storedToken = refreshTokenRepository.findWithLockByTokenHash(tokenHash)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.INVALID_TOKEN));

        if (storedToken.isUsed()) {
            int revokedCount = refreshTokenRepository.revokeAllByTokenFamilyId(storedToken.getTokenFamilyId());
            log.warn(
                    "Refresh token reuse detected! userId={}, tokenFamilyId={}, revokedTokens={}",
                    storedToken.getUserId(),
                    storedToken.getTokenFamilyId(),
                    revokedCount
            );
            eventPublisher.publishEvent(new SecurityAuditEvent(
                    storedToken.getUserId(),
                    SecurityAuditEventType.REFRESH_TOKEN_REUSE_DETECTED,
                    "tokenFamily:" + storedToken.getTokenFamilyId(),
                    metadata.clientIp(),
                    Map.of("revokedCount", revokedCount)
            ));
            throw new BusinessException(AuthErrorCode.REFRESH_TOKEN_REUSED);
        }

        Instant now = Instant.now();
        if (storedToken.isRevoked()) {
            throw new BusinessException(SecurityErrorCode.INVALID_TOKEN);
        }
        if (storedToken.isExpired(now)) {
            throw new BusinessException(SecurityErrorCode.EXPIRED_TOKEN);
        }

        User user = userRepository.findByIdAndDeletedAtIsNull(storedToken.getUserId())
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.INVALID_TOKEN));
        if (user.isCurrentlyLocked(now)) {
            throw new BusinessException(AuthErrorCode.ACCOUNT_LOCKED);
        }

        storedToken.markUsed();
        return issueAndPersistTokenPair(user, storedToken.getTokenFamilyId(), metadata, now);
    }

    @Transactional
    public void logout(Long currentUserId, @Nullable String rawRefreshToken) {
        if (!StringUtils.hasText(rawRefreshToken)) {
            return;
        }
        String tokenHash = jwtTokenProvider.hashRefreshToken(rawRefreshToken);
        refreshTokenRepository.findByTokenHash(tokenHash)
                .filter(token -> token.getUserId().equals(currentUserId))
                .ifPresent(token -> refreshTokenRepository.revokeAllByTokenFamilyId(token.getTokenFamilyId()));
    }

    @EventListener
    @Transactional
    public void onUserWithdrawn(UserWithdrawnEvent event) {
        refreshTokenRepository.revokeAllByUserId(event.userId());
    }

    /**
     * 비밀번호 변경 = 자격 증명 교체. 탈취된 기존 세션이 남아 있지 않도록 같은 트랜잭션에서 모든 Refresh Token을 폐기한다.
     * (이미 발급된 Access Token은 짧은 TTL 동안만 유효하며, 갱신은 불가능해진다.)
     */
    @EventListener
    @Transactional
    public void onUserPasswordChanged(UserPasswordChangedEvent event) {
        int revokedCount = refreshTokenRepository.revokeAllByUserId(event.userId());
        eventPublisher.publishEvent(new SecurityAuditEvent(
                event.userId(),
                SecurityAuditEventType.PASSWORD_CHANGED,
                "user:" + event.userId(),
                null,
                Map.of("revokedRefreshTokens", revokedCount)
        ));
    }

    private void handleFailedCredentials(
            String normalizedEmail,
            ClientRequestMetadata metadata,
            Instant now
    ) {
        User existingUser = userRepository.findByEmailAndDeletedAtIsNull(normalizedEmail).orElse(null);
        if (existingUser == null) {
            eventPublisher.publishEvent(new SecurityAuditEvent(
                    null,
                    SecurityAuditEventType.LOGIN_FAILED,
                    "email:" + normalizedEmail,
                    metadata.clientIp(),
                    Map.of("reason", "USER_NOT_FOUND")
            ));
            return;
        }

        // 동시 실패 요청 간 Lost Update 방지: 행 잠금을 잡고 커밋된 최신 카운터를 다시 읽은 뒤 증가시킨다.
        userRepository.refreshWithPessimisticLock(existingUser);
        boolean newlyLocked = existingUser.recordLoginFailure(
                MAX_FAILED_LOGIN_ATTEMPTS,
                ACCOUNT_LOCK_DURATION,
                now
        );
        userRepository.flush();

        eventPublisher.publishEvent(new SecurityAuditEvent(
                existingUser.getId(),
                SecurityAuditEventType.LOGIN_FAILED,
                "user:" + existingUser.getId(),
                metadata.clientIp(),
                Map.of("failedAttempts", existingUser.getFailedLoginAttempts())
        ));

        if (newlyLocked) {
            eventPublisher.publishEvent(new SecurityAuditEvent(
                    existingUser.getId(),
                    SecurityAuditEventType.ACCOUNT_LOCKED,
                    "user:" + existingUser.getId(),
                    metadata.clientIp(),
                    Map.of(
                            "failedAttempts", existingUser.getFailedLoginAttempts(),
                            "lockMinutes", ACCOUNT_LOCK_DURATION.toMinutes()
                    )
            ));
            throw new BusinessException(AuthErrorCode.ACCOUNT_LOCKED);
        }
    }

    private TokenResponse issueAndPersistTokenPair(
            User user,
            String tokenFamilyId,
            ClientRequestMetadata metadata,
            Instant now
    ) {
        String accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
        String rawRefreshToken = jwtTokenProvider.generateOpaqueRefreshToken();
        String refreshTokenHash = jwtTokenProvider.hashRefreshToken(rawRefreshToken);
        Instant refreshExpiresAt = now.plus(jwtTokenProvider.getProperties().refreshExpiration());

        RefreshToken entity = RefreshToken.issue(
                user.getId(),
                tokenFamilyId,
                refreshTokenHash,
                refreshExpiresAt,
                metadata.userAgent(),
                metadata.clientIp(),
                now
        );
        refreshTokenRepository.save(entity);

        long accessExpiresIn = jwtTokenProvider.getProperties().accessExpiration().toSeconds();
        return TokenResponse.bearer(accessToken, rawRefreshToken, accessExpiresIn);
    }
}
