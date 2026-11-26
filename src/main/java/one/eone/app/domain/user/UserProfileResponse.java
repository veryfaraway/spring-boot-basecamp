package one.eone.app.domain.user;

import java.time.Instant;
import java.util.Set;

public record UserProfileResponse(
        Long userId,
        String email,
        String name,
        UserStatus status,
        Set<String> authorities,
        Instant createdAt
) {

    public static UserProfileResponse from(User user, Set<String> authorities) {
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getStatus(),
                Set.copyOf(authorities),
                user.getCreatedAt()
        );
    }
}
