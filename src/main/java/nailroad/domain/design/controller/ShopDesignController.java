package nailroad.domain.design.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.design.dto.request.DesignRegistrationRequest;
import nailroad.domain.design.dto.response.DesignRegistrationResponse;
import nailroad.domain.design.service.DesignRegistrationService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shops/{shopId}/designs")
@RequiredArgsConstructor
@Tag(name = "Design", description = "디자인 검색 API")
public class ShopDesignController {

	private final DesignRegistrationService designRegistrationService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "디자인 등록", description = """
		승인된 샵의 소유자가 디자인을 등록합니다. 이미지는 DESIGN 용도로 업로드 URL을 발급받아 먼저 올립니다.
		AI가 이미지를 분류해 스타일·쉐입·컬러·해시태그를 붙이며, 몇 초 걸릴 수 있습니다.
		분류에 실패하면 디자인을 저장하지 않으므로 같은 이미지 키로 다시 요청하면 됩니다.
		""")
	public ApiResponse<DesignRegistrationResponse> register(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId,
		@Valid @RequestBody DesignRegistrationRequest request
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.onCreated(designRegistrationService.register(user.getId(), shopId, request));
	}
}
