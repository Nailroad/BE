package nailroad.domain.estimate.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.dto.ShopEstimateListResponse;
import nailroad.domain.estimate.enums.EstimateListFilter;
import nailroad.domain.estimate.service.EstimateQueryService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shops/{shopId}/estimates")
@RequiredArgsConstructor
@Tag(name = "Estimate", description = "견적 요청 API")
public class ShopEstimateController {

	private final EstimateQueryService estimateQueryService;

	@GetMapping
	@Operation(summary = "샵 견적 목록 조회 (사장님)", description = """
		내 샵에 들어온 견적 요청을 최신순으로 조회합니다. 샵 소유자만 조회할 수 있습니다.
		status: ALL(전체), PENDING(응답 대기), PROPOSED(응답 완료), CLOSED(만료/거절).
		만료 시각이 지난 응답 대기와, 견적서를 보낸 뒤 24시간 안에 고객이 고르지 않은 응답 완료는 CLOSED에 포함되고 EXPIRED로 내려갑니다.
		""")
	public ApiResponse<ShopEstimateListResponse> getList(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId,
		@Parameter(description = "상태 탭 (기본 ALL)") @RequestParam(required = false) EstimateListFilter status,
		@Parameter(description = "이전 응답의 nextCursor") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 개수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.onSuccess("견적 목록을 조회했습니다.",
			estimateQueryService.getShopEstimates(user.getId(), shopId, status, cursor, size));
	}
}
