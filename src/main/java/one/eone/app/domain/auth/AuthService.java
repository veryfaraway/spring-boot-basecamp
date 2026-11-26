package one.eone.app.domain.auth;

import java.time.Instant;
import java.util.UUID;
import one.eone.app.domain.user.User;
import one.eone.app.domain.user.UserRepository;
import one.eone.app.domain.user.UserWithdrawnEvent;
import one.eone.app.global.error.BusinessException;
import one.eone.app.global.security.JwtTokenProvider;
import one.eone.app.global.security.SecurityErrorCode;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtTokenProvider jwtTokenProvider;

    public AuthService(
            AuthenticationManager authenticationManager,
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            JwtTokenProvider jwtTokenProvider
    ) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Transactional
    public TokenResponse login(LoginRequest request, ClientRequestMetadata metadata) {
        String normalizedEmail = User.normalizeEmail(request.email());

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
            );
        } catch (LockedException ex) {
            throw new BusinessException(AuthErrorCode.ACCOUNT_LOCKED);
        } catch (BadCredentialsException ex) {
            throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
        } catch (AuthenticationException ex) {
            throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
        }

        if (!(authentication.getPrincipal() instanceof CustomUserDetails principal)) {
            throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
        }

        Instant now = Instant.now();
        User user = userRepository.findByIdAndDeletedAtIsNull(principal.userId())
                .orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));
        if (user.isCurrentlyLocked(now)) {
            throw new BusinessException(AuthErrorCode.ACCOUNT_LOCKED);
        }
        user.recordLoginSuccess();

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
