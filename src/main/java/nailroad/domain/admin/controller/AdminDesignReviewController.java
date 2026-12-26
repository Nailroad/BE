package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ReviewListResponse;
import nailroad.domain.admin.service.AdminDesignService;
import nailroad.global.response.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/designs")
@Tag(name = "Admin Design Review", description = "관리자 AI 검수 탭 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminDesignReviewController {

	private final AdminDesignService adminDesignService;

	@GetMapping
	@Operation(summary = "AI 검수 목록 조회", description = "검수 대기 또는 완료 디자인을 태그와 함께 최신순으로 조회합니다. 두 탭의 개수도 내려줍니다.")
	public ApiResponse<ReviewListResponse> getList(
		@Parameter(description = "false 검수 대기, true 검수 완료") @RequestParam(defaultValue = "false") boolean reviewed,
		@Parameter(description = "이전 응답의 nextCursor. 첫 페이지는 비워 둡니다.") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 개수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("AI 검수 목록을 조회했습니다.", adminDesignService.getReviewList(reviewed, cursor, size));
	}
}
