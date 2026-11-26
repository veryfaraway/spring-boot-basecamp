package one.eone.app.domain.user;

import java.time.Instant;

public record SignupResponse(
        Long userId,
        String email,
        String name,
        Instant createdAt
) {

    public static SignupResponse from(User user) {
        return new SignupResponse(
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getCreatedAt()
        );
    }
}
