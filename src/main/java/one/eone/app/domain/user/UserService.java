package one.eone.app.domain.user;

import one.eone.app.global.error.BusinessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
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
            return SignupResponse.from(savedUser);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(UserErrorCode.USER_DUPLICATE_EMAIL);
        }
    }
}
