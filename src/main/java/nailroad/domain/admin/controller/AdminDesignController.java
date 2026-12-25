package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.request.DesignVisibilityRequest;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ListResponse;
import nailroad.domain.admin.service.AdminDesignService;
import nailroad.domain.design.dto.request.DesignRegistrationRequest;
import nailroad.domain.design.dto.response.DesignRegistrationResponse;
import nailroad.domain.design.service.DesignRegistrationService;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
	private final AdminDesignService adminDesignService;

	@GetMapping
	@Operation(summary = "샵 디자인 목록 조회", description = "숨긴 디자인까지 노출 순서대로 모두 조회합니다. 페이지를 나누지 않습니다.")
	public ApiResponse<ListResponse> getList(@PathVariable Long shopId) {
		return ApiResponse.onSuccess("샵 디자인 목록을 조회했습니다.", adminDesignService.getList(shopId));
	}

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

	@PatchMapping("/{designId}")
	@Operation(summary = "디자인 공개 여부 변경", description = "숨긴 디자인은 고객에게 보이지 않습니다. 기존 견적에는 그대로 보입니다.")
	public ApiResponse<Void> changeVisibility(
		@PathVariable Long shopId,
		@PathVariable Long designId,
		@Valid @RequestBody DesignVisibilityRequest request
	) {
		adminDesignService.changeVisibility(shopId, designId, request.visible());
		return ApiResponse.onSuccess("디자인 공개 여부를 변경했습니다.");
	}

	@DeleteMapping("/{designId}")
	@Operation(summary = "디자인 삭제", description = "삭제하면 되돌릴 수 없습니다. 기존 견적에는 그대로 보입니다.")
	public ApiResponse<Void> delete(@PathVariable Long shopId, @PathVariable Long designId) {
		adminDesignService.delete(shopId, designId);
		return ApiResponse.onSuccess("디자인을 삭제했습니다.");
	}
}
