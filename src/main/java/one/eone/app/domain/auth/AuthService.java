package one.eone.app.domain.auth;

import java.time.Instant;
import one.eone.app.domain.user.User;
import one.eone.app.domain.user.UserRepository;
import one.eone.app.global.error.BusinessException;
import one.eone.app.global.security.JwtTokenProvider;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final JwtTokenProvider jwtTokenProvider;

    public AuthService(
            AuthenticationManager authenticationManager,
            UserRepository userRepository,
            JwtTokenProvider jwtTokenProvider
    ) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Transactional
    public TokenResponse login(LoginRequest request) {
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

        User user = userRepository.findByIdAndDeletedAtIsNull(principal.userId())
                .orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));
        if (user.isCurrentlyLocked(Instant.now())) {
            throw new BusinessException(AuthErrorCode.ACCOUNT_LOCKED);
        }
        user.recordLoginSuccess();

        String accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
        String refreshToken = jwtTokenProvider.generateOpaqueRefreshToken();
        long expiresIn = jwtTokenProvider.getProperties().accessExpiration().toSeconds();

        return TokenResponse.bearer(accessToken, refreshToken, expiresIn);
    }
}
