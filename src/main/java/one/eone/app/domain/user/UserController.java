package one.eone.app.domain.user;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import one.eone.app.global.common.ApiResponse;
import one.eone.app.global.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "User", description = "내 프로필 조회, 정보·비밀번호 변경 및 회원 탈퇴 API")
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @Operation(summary = "내 프로필 및 보유 권한 조회")
    @GetMapping("/me")
    public ApiResponse<UserProfileResponse> getMyProfile(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ApiResponse.ok(userService.getMyProfile(currentUser.userId(), currentUser.authorities()));
    }

    @Operation(summary = "내 이름·비밀번호 변경")
    @PatchMapping("/me")
    public ApiResponse<UserProfileResponse> updateMyProfile(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdateUserProfileRequest request
    ) {
        return ApiResponse.ok(userService.updateMyProfile(currentUser.userId(), request, currentUser.authorities()));
    }

    @Operation(summary = "회원 탈퇴 (소프트 삭제)")
    @DeleteMapping("/me")
    public ApiResponse<Void> withdraw(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        userService.withdraw(currentUser.userId());
        return ApiResponse.ok();
    }
}
