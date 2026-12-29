package nailroad.domain.estimate.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.dto.EstimateDeclineRequest;
import nailroad.domain.estimate.dto.EstimateProposalRequest;
import nailroad.domain.estimate.dto.ShopEstimateDetailResponse;
import nailroad.domain.estimate.dto.ShopEstimateListResponse;
import nailroad.domain.estimate.enums.EstimateListFilter;
import nailroad.domain.estimate.service.EstimateAnswerService;
import nailroad.domain.estimate.service.EstimateQueryService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shops/{shopId}/estimates")
@RequiredArgsConstructor
@Tag(name = "Estimate", description = "견적 요청 API")
public class ShopEstimateController {

	private final EstimateQueryService estimateQueryService;
	private final EstimateAnswerService estimateAnswerService;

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

	@GetMapping("/{estimateResponseId}")
	@Operation(summary = "샵 견적 상세 조회 (사장님)", description = """
		내 샵에 들어온 견적 요청 하나를 조회합니다. 샵 소유자만 조회할 수 있습니다.
		estimateResponseId는 목록 조회의 estimateResponseId입니다. 다른 샵의 견적이면 404를 반환합니다.
		상태는 목록과 같은 규칙으로 내려갑니다. 견적서를 보냈으면 proposal에 가격, 소요 시간, 예약 가능 일정이 담기고, 보내기 전이면 null입니다.
		""")
	public ApiResponse<ShopEstimateDetailResponse> getDetail(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId,
		@PathVariable Long estimateResponseId
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.onSuccess("견적 상세를 조회했습니다.",
			estimateQueryService.getShopEstimate(user.getId(), shopId, estimateResponseId));
	}

	@PostMapping("/{estimateResponseId}/proposal")
	@Operation(summary = "견적 전달하기 (사장님)", description = """
		대기 중인 견적 요청에 견적서를 보냅니다. 샵 소유자만 보낼 수 있습니다.
		schedules에는 고객 희망 날짜 중 가능한 날짜만 넣고, 날짜마다 디자이너 한 명을 고릅니다.
		떨어진 시간대는 같은 날짜로 나눠서 보냅니다. 시간이 겹치면 400을 반환합니다.
		ANY(시간 무관)면 그날 영업시간 전체가, RANGE(시간 지정)면 영업시간 안의 1시간 단위 구간이 예약 가능 시간이 됩니다.
		예약 가능 시간은 예상 소요 시간보다 길어야 합니다. 오늘이나 지난 날짜, 휴무일은 보낼 수 없습니다.
		보내면 상태가 PROPOSED가 되고, 고객에게 알림이 갑니다. 이미 답변했거나 만료된 요청이면 409를 반환합니다.
		""")
	public ApiResponse<Void> propose(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId,
		@PathVariable Long estimateResponseId,
		@Valid @RequestBody EstimateProposalRequest request
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		estimateAnswerService.propose(user.getId(), shopId, estimateResponseId, request);
		return ApiResponse.onSuccess("견적서를 보냈습니다.");
	}

	@PostMapping("/{estimateResponseId}/decline")
	@Operation(summary = "시술 불가 (사장님)", description = """
		대기 중인 견적 요청을 시술 불가로 거절합니다. 샵 소유자만 할 수 있습니다.
		사유는 20자까지 입력할 수 있고, 고객에게 알림이 갑니다. 이미 답변했거나 만료된 요청이면 409를 반환합니다.
		""")
	public ApiResponse<Void> decline(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId,
		@PathVariable Long estimateResponseId,
		@Valid @RequestBody EstimateDeclineRequest request
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		estimateAnswerService.decline(user.getId(), shopId, estimateResponseId, request.reason());
		return ApiResponse.onSuccess("시술 불가로 답변했습니다.");
	}
}
