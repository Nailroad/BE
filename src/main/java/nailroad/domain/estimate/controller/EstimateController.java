package nailroad.domain.estimate.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse;
import nailroad.domain.estimate.dto.CustomerEstimateListResponse;
import nailroad.domain.estimate.dto.EstimateCandidateShopResponse;
import nailroad.domain.estimate.dto.EstimateCreateRequest;
import nailroad.domain.estimate.dto.EstimateCreateResponse;
import nailroad.domain.estimate.enums.CustomerEstimateFilter;
import nailroad.domain.estimate.service.CustomerEstimateQueryService;
import nailroad.domain.estimate.service.EstimateCandidateService;
import nailroad.domain.estimate.service.EstimateService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/estimates")
@RequiredArgsConstructor
@Tag(name = "Estimate", description = "견적 요청 API")
public class EstimateController {

	private final EstimateService estimateService;
	private final EstimateCandidateService estimateCandidateService;
	private final CustomerEstimateQueryService customerEstimateQueryService;

	@GetMapping
	@Operation(summary = "내 견적 목록 조회 (고객)", description = """
		내가 보낸 견적 요청을 최신순으로 조회합니다. 첫 페이지는 cursor 없이, 다음 페이지는 이전 응답의 nextCursor로 요청합니다.
		status 탭: ALL(전체), REQUESTED(견적 요청), ARRIVED(견적 도착), RESERVED(예약 완료), CLOSED(만료/거절).
		견적 상태는 위에서부터 먼저 맞는 것으로 정합니다.
		RESERVED: 이 견적으로 잡은 예약이 진행 중이거나 시술이 끝남 (거절·취소된 예약은 제외)
		ARRIVED: 만료 전 견적서가 하나 이상 있음
		REQUESTED: 답변을 기다리는(만료 전) 샵이 남아 있음
		DECLINED: 모든 샵이 견적 요청이나 예약을 거절함
		EXPIRED: 그 밖의 경우 (요청이나 견적서가 만료됨)
		""")
	public ApiResponse<CustomerEstimateListResponse> getMyEstimates(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Parameter(description = "상태 탭 (기본 ALL)") @RequestParam(required = false) CustomerEstimateFilter status,
		@Parameter(description = "이전 응답의 nextCursor") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 개수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.onSuccess("견적 목록을 조회했습니다.",
			customerEstimateQueryService.getMyEstimates(user.getId(), status, cursor, size));
	}

	@GetMapping("/{estimateId}")
	@Operation(summary = "내 견적 상세 조회 (고객)", description = """
		내 견적 요청과 요청을 받은 샵별 답변을 조회합니다. 견적 알림(견적 도착·시술 불가)의 targetId가 estimateId입니다.
		견적 도착(PROPOSED)이면 proposal.schedules의 estimateScheduleId와 startTimes 중 하나로 예약을 신청합니다.
		거절(DECLINED)이면 declineReason에 샵이 남긴 사유가 있고, 예약을 거절한 견적이면 null입니다.
		내 견적이 아니면 404입니다.
		""")
	public ApiResponse<CustomerEstimateDetailResponse> getMyEstimate(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long estimateId
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.onSuccess("견적 상세를 조회했습니다.",
			customerEstimateQueryService.getMyEstimate(user.getId(), estimateId));
	}

	@GetMapping("/candidate-shops")
	@Operation(summary = "여러 샵 견적 후보 샵 조회", description = """
		선택 위치에서 반경(0.5/1/1.5km) 안의 샵 정보 등록을 마친 영업 중인 샵을 가까운 순으로 돌려줍니다. 내 샵은 빠집니다.
		이미 진행 중인 요청이 2건인 샵은 requestable=false로 표시됩니다.
		고객이 이 목록에서 고른 샵 ID를 견적 요청 등록(REGION)의 shopIds로 보냅니다.
		""")
	public ApiResponse<EstimateCandidateShopResponse> findCandidateShops(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Parameter(description = "선택 위치의 위도") @RequestParam(required = false) BigDecimal latitude,
		@Parameter(description = "선택 위치의 경도") @RequestParam(required = false) BigDecimal longitude,
		@Parameter(description = "검색 반경(km). 0.5, 1, 1.5 중 하나") @RequestParam(required = false) Double radiusKm
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.onSuccess("견적 후보 샵을 조회했습니다.",
			estimateCandidateService.findCandidates(user.getId(), latitude, longitude, radiusKm));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "견적 요청 등록 (지정샵 / 여러 샵)", description = """
		designId(디자인 상세) 또는 imageKey(직접 업로드) 중 하나를 보냅니다. 희망 일정은 내일부터 14일 후까지, 1시간 단위입니다.
		한 날짜에 떨어진 시간을 여러 개 보낼 수 있고, 서로 겹치면 400입니다.
		SINGLE은 shopId가 필요하고, 모든 일정이 샵 영업시간 안에 있어야 합니다.
		REGION은 latitude, longitude, radiusKm(0.5/1/1.5)와, 후보 샵 조회에서 고객이 고른 shopIds가 필요합니다.
		서버는 고른 샵이 여전히 반경 안의 영업 중인 샵인지(409), 희망 일정 하나라도 영업시간과 겹치는지(400),
		진행 중인 요청이 2건 미만인지(409) 다시 확인하고, 하나라도 어긋나면 요청 전체를 거절합니다.
		디자인(designId)으로 요청할 때는 SINGLE만 가능하고, shopId는 디자인을 올린 샵이어야 합니다.
		""")
	public ApiResponse<EstimateCreateResponse> create(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Valid @RequestBody EstimateCreateRequest request
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.onCreated(estimateService.create(user.getId(), request));
	}
}
