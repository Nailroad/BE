package nailroad.domain.notification.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FcmTokenRequest(
	@NotBlank @Size(max = 1024) @Schema(description = "프론트에서 Firebase로 발급받은 현재 기기의 FCM 토큰") String token
) {
}
