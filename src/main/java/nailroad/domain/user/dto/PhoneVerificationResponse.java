package nailroad.domain.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import nailroad.domain.user.enums.AuthProvider;

public record PhoneVerificationResponse(
		@Schema(description = "이 번호로 이미 가입한 회원의 소셜. 없으면 null이고 가입을 이어갑니다. "
			+ "값이 있으면 가입을 멈추고 이 소셜로 로그인하도록 안내합니다.", example = "KAKAO")
		AuthProvider existingProvider) {
}
