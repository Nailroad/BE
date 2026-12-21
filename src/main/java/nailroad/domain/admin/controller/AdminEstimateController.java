package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.Detail;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.ListResponse;
import nailroad.domain.admin.service.AdminEstimateService;
import nailroad.domain.estimate.enums.CustomerEstimateFilter;
import nailroad.global.response.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/estimates")
@Tag(name = "Admin Management", description = "관리자 관리 탭 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminEstimateController {

	private final AdminEstimateService adminEstimateService;

	@GetMapping
	@Operation(summary = "견적 내역 목록 조회", description = """
		모든 고객의 견적 요청을 최신순으로 조회합니다. 고객 견적 목록과 같은 상태 규칙으로 탭을 거릅니다.
		""")
	public ApiResponse<ListResponse> getList(
		@Parameter(description = "상태 탭 (REQUESTED 견적 요청, ARRIVED 견적 도착, RESERVED 매칭 완료, CLOSED 만료/거절). 비우면 전체")
		@RequestParam(required = false) CustomerEstimateFilter status,
		@Parameter(description = "이전 응답의 nextCursor. 첫 페이지는 비워 둡니다.") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 개수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("견적 내역을 조회했습니다.", adminEstimateService.getList(status, cursor, size));
	}

	@GetMapping("/{estimateId}")
	@Operation(summary = "견적 내역 상세 조회", description = """
		견적 요청 내용과 샵별 응답 현황을 조회합니다.
		샵 응답 상태는 ANSWERED(응답 완료), PENDING(응답 대기), DECLINED(시술 불가), EXPIRED(만료)입니다.
		""")
	public ApiResponse<Detail> getDetail(@PathVariable Long estimateId) {
		return ApiResponse.onSuccess("견적 내역 상세를 조회했습니다.", adminEstimateService.getDetail(estimateId));
	}
}
