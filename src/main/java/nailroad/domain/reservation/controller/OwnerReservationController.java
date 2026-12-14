package nailroad.domain.reservation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.ListResponse;
import nailroad.domain.reservation.service.OwnerReservationService;
import nailroad.domain.user.entity.User;
import nailroad.global.response.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/owner/reservations")
@Tag(name = "Owner", description = "사장님 API (사장님 계정만 사용할 수 있습니다)")
public class OwnerReservationController {

	private final OwnerReservationService ownerReservationService;

	@GetMapping
	@Operation(summary = "사장님 예약 목록 조회", description = """
		내 샵의 예약을 모든 상태 그대로, 최근에 신청한 순서로 조회합니다.
		다음 페이지는 응답의 nextCursor(마지막 예약 ID)를 cursor에 담아 요청합니다. nextCursor가 null이면 마지막 페이지입니다.
		""")
	public ApiResponse<ListResponse> getList(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Parameter(description = "이전 응답의 nextCursor에 담긴 마지막 예약 ID. 첫 페이지는 비워 둡니다.") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 예약 수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("예약 목록을 조회했습니다.", ownerReservationService.getList(user.getId(), cursor, size));
	}

	@GetMapping("/{reservationId}")
	@Operation(summary = "사장님 예약 상세 조회",
		description = "내 샵의 예약 상세를 조회합니다. 다른 샵의 예약이면 찾을 수 없다고 응답합니다. 상태별 버튼은 status로 정합니다.")
	public ApiResponse<DetailResponse> getDetail(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long reservationId
	) {
		return ApiResponse.onSuccess("예약 상세를 조회했습니다.",
			ownerReservationService.getDetail(user.getId(), reservationId));
	}
}
