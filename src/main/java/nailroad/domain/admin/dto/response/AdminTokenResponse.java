package nailroad.domain.admin.dto.response;

public record AdminTokenResponse(String accessToken, String tokenType, long expiresInSeconds) {
}
