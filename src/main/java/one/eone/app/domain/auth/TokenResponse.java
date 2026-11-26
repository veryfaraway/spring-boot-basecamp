package one.eone.app.domain.auth;

public record TokenResponse(
        String tokenType,
        String accessToken,
        String refreshToken,
        long accessTokenExpiresIn
) {

    public static TokenResponse bearer(String accessToken, String refreshToken, long accessTokenExpiresIn) {
        return new TokenResponse("Bearer", accessToken, refreshToken, accessTokenExpiresIn);
    }
}
