package one.eone.app.domain.auth;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import one.eone.app.domain.user.User;
import one.eone.app.domain.user.UserStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public record CustomUserDetails(
        Long userId,
        String email,
        String passwordHash,
        boolean active,
        boolean nonLocked
) implements UserDetails {

    public static CustomUserDetails from(User user, Instant now) {
        return new CustomUserDetails(
                user.getId(),
                user.getEmail(),
                user.getPasswordHash(),
                user.getStatus() != UserStatus.WITHDRAWN && user.getDeletedAt() == null,
                !user.isCurrentlyLocked(now)
        );
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of();
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonLocked() {
        return nonLocked;
    }

    @Override
    public boolean isEnabled() {
        return active;
    }
}
