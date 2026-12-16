package nailroad.domain.admin.dto;

public record AdminTokenResponse(String accessToken, String tokenType, long expiresInSeconds) {
}
