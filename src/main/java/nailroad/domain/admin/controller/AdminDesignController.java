package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.design.dto.request.DesignRegistrationRequest;
import nailroad.domain.design.dto.response.DesignRegistrationResponse;
import nailroad.domain.design.service.DesignRegistrationService;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/shops/{shopId}/designs")
@Tag(name = "Admin Portfolio", description = "관리자 포트폴리오 탭 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminDesignController {

	private final DesignRegistrationService designRegistrationService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "디자인 등록", description = """
		승인된 샵의 디자인을 대신 등록합니다. AI가 이미지를 분류하며 몇 초 걸릴 수 있습니다.
		이미지는 이미지 업로드 URL 발급 API(purpose=DESIGN, shopId)로 먼저 올리고, 받은 imageKey를 보냅니다.
		""")
	public ApiResponse<DesignRegistrationResponse> register(
		@PathVariable Long shopId,
		@Valid @RequestBody DesignRegistrationRequest request
	) {
		return ApiResponse.onCreated(designRegistrationService.registerByAdmin(shopId, request));
	}
}
