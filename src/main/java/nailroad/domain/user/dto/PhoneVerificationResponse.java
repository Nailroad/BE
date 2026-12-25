package nailroad.domain.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record PhoneVerificationResponse(
		@Schema(description = "이미 가입한 회원의 번호라서 지금 로그인한 소셜 계정을 그 회원에 연결했는지 여부. "
			+ "true면 가입 절차를 멈추고 /api/v1/auth/reissue를 호출해 기존 회원의 토큰을 받습니다.")
		boolean linkedToExistingAccount) {
}
