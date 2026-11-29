package one.eone.app.domain.user;

import java.time.Instant;
import java.util.Set;
import one.eone.app.global.error.BusinessException;
import one.eone.app.global.error.CommonErrorCode;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;

    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public SignupResponse signup(SignupRequest request) {
        String normalizedEmail = User.normalizeEmail(request.email());
        if (userRepository.existsByEmailAndDeletedAtIsNull(normalizedEmail)) {
            throw new BusinessException(UserErrorCode.USER_DUPLICATE_EMAIL);
        }

        String passwordHash = passwordEncoder.encode(request.password());
        User newUser = User.create(normalizedEmail, passwordHash, request.name());

        try {
            User savedUser = userRepository.saveAndFlush(newUser);
            eventPublisher.publishEvent(new UserSignedUpEvent(savedUser.getId()));
            return SignupResponse.from(savedUser);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(UserErrorCode.USER_DUPLICATE_EMAIL);
        }
    }

    public UserProfileResponse getMyProfile(Long userId, Set<String> authorities) {
        User user = findActiveUserById(userId);
        return UserProfileResponse.from(user, authorities);
    }

    @Transactional
    public UserProfileResponse updateMyProfile(
            Long userId,
            UpdateUserProfileRequest request,
            Set<String> authorities
    ) {
        User user = findActiveUserById(userId);

        if (StringUtils.hasText(request.name())) {
            user.changeName(request.name());
        }

        if (StringUtils.hasText(request.newPassword())) {
            if (!StringUtils.hasText(request.currentPassword())) {
                throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE, "비밀번호 변경 시 현재 비밀번호는 필수입니다.");
            }
            if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
                throw new BusinessException(UserErrorCode.INVALID_CURRENT_PASSWORD);
            }
            user.changePassword(passwordEncoder.encode(request.newPassword()));
            eventPublisher.publishEvent(new UserPasswordChangedEvent(userId));
        }

        return UserProfileResponse.from(user, authorities);
    }

    @Transactional
    public void withdraw(Long userId) {
        User user = findActiveUserById(userId);
        user.withdraw(Instant.now());
        eventPublisher.publishEvent(new UserWithdrawnEvent(userId));
    }

    private User findActiveUserById(Long userId) {
        return userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));
    }
}
