package nailroad.domain.reservation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.reservation.dto.request.ReservationRejectRequest;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.ListResponse;
import nailroad.domain.reservation.enums.OwnerReservationFilter;
import nailroad.domain.reservation.service.OwnerReservationService;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.domain.user.entity.User;
import nailroad.global.response.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/owner/reservations")
@Tag(name = "Owner", description = "사장님 API (사장님 계정만 사용할 수 있습니다)")
public class OwnerReservationController {

	private final OwnerReservationService ownerReservationService;
	private final ReservationService reservationService;

	@GetMapping
	@Operation(summary = "사장님 예약 목록 조회", description = """
		내 샵의 예약을 최근에 신청한 순서로 조회합니다.
		status: ALL(전체), REQUESTED(승인 대기), DEPOSIT_PENDING(입금 대기), CONFIRMED(예약 확정), CANCELLED(예약 취소).
		""")
	public ApiResponse<ListResponse> getList(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Parameter(description = "상태 필터 (기본 ALL)") @RequestParam(required = false) OwnerReservationFilter status,
		@Parameter(description = "이전 응답의 nextCursor에 담긴 마지막 예약 ID. 첫 페이지는 비워 둡니다.") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 예약 수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("예약 목록을 조회했습니다.",
			ownerReservationService.getList(user.getId(), status, cursor, size));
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

	@PatchMapping("/{reservationId}/approve")
	@Operation(summary = "예약 승인", description = """
		예약 대기(REQUESTED) 중인 내 샵의 예약을 승인합니다. 예약은 입금 대기(DEPOSIT_PENDING)가 되고,
		고객은 승인 후 2시간 안에 예약금을 입금해야 합니다.
		신청 후 24시간이 지났거나 시술 시작 시각이 지난 예약은 처리할 수 없습니다.
		""")
	public ApiResponse<Void> approve(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long reservationId
	) {
		reservationService.approve(user.getId(), reservationId);
		return ApiResponse.onSuccess("예약을 승인했습니다.");
	}

	@PatchMapping("/{reservationId}/reject")
	@Operation(summary = "예약 거절", description = """
		예약 대기(REQUESTED) 중인 내 샵의 예약을 거절합니다. 예약은 예약 불가(REJECTED), 견적은 거절(DECLINED)이 됩니다.
		거절 사유는 선택이며, 요청 본문 없이 보내도 됩니다.
		신청 후 24시간이 지났거나 시술 시작 시각이 지난 예약은 처리할 수 없습니다.
		""")
	public ApiResponse<Void> reject(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long reservationId,
		@Valid @RequestBody(required = false) ReservationRejectRequest request
	) {
		reservationService.reject(user.getId(), reservationId, request == null ? null : request.reason());
		return ApiResponse.onSuccess("예약을 거절했습니다.");
	}

	@PatchMapping("/{reservationId}/confirm")
	@Operation(summary = "예약 최종 확정", description = """
		송금 완료(DEPOSIT_CONFIRMED)된 내 샵의 예약을 확정합니다. 예약은 예약 확정(CONFIRMED)이 됩니다.
		확정하면 고객의 다른 진행 중인 견적 요청과 제안이 모두 닫힙니다.
		시술 시작 시각이 지난 예약은 확정할 수 없습니다.
		""")
	public ApiResponse<Void> confirm(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long reservationId
	) {
		reservationService.confirm(user.getId(), reservationId);
		return ApiResponse.onSuccess("예약을 확정했습니다.");
	}
}
