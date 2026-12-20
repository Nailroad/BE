package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.request.AdminLoginRequest;
import nailroad.domain.admin.dto.response.AdminTokenResponse;
import nailroad.domain.admin.service.AdminAuthService;
import nailroad.global.response.ApiResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/auth")
@Tag(name = "Admin", description = "관리자 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminAuthController {

	private final AdminAuthService adminAuthService;

	@PostMapping("/login")
	@Operation(summary = "관리자 로그인", description = """
		관리자 아이디와 비밀번호로 관리자 토큰을 발급합니다. 토큰은 2시간 뒤 만료되며 재발급 없이 다시 로그인합니다.
		""")
	public ApiResponse<AdminTokenResponse> login(@Valid @RequestBody AdminLoginRequest request) {
		return ApiResponse.onSuccess("관리자로 로그인했습니다.",
			adminAuthService.login(request.loginId(), request.password()));
	}
}
