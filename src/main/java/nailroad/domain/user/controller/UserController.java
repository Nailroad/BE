package nailroad.domain.user.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.service.UserWithdrawalService;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import nailroad.global.security.util.AuthCookieUtil;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
@Tag(name = "User", description = "회원 API")
public class UserController {

	private final UserWithdrawalService userWithdrawalService;
	private final AuthCookieUtil authCookieUtil;

	@DeleteMapping("/me")
	@Operation(summary = "회원 탈퇴",
		description = "진행 중인 예약이나 등록한 샵이 있으면 탈퇴할 수 없습니다. 탈퇴하면 리프레시 토큰 쿠키도 만료시킵니다.")
	public ApiResponse<Void> withdraw(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		HttpServletResponse response
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		userWithdrawalService.withdraw(user.getId());
		response.addHeader(HttpHeaders.SET_COOKIE, authCookieUtil.clearRefreshToken().toString());
		return ApiResponse.onSuccess("회원 탈퇴가 완료되었습니다.");
	}
}
