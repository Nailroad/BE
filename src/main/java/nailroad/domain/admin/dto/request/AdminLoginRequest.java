package nailroad.domain.admin.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record AdminLoginRequest(
	@Schema(description = "관리자 아이디") @NotBlank String loginId,
	@Schema(description = "관리자 비밀번호") @NotBlank String password
) {
}
