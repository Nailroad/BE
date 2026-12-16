package nailroad.domain.reservation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.reservation.dto.response.AdminReservationQueryResponse.DepositPendingItem;
import nailroad.domain.reservation.service.AdminReservationService;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.global.response.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/reservations")
@Tag(name = "Admin", description = "관리자 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminReservationController {

	private final AdminReservationService adminReservationService;
	private final ReservationService reservationService;

	@GetMapping
	@Operation(summary = "입금 대기 예약 목록 조회", description = """
		입금 대기(DEPOSIT_PENDING) 예약을 입금 기한이 가까운 순으로 조회합니다.
		입금 기한이 지난 예약은 몇 분 안에 자동 취소되며, 그 전에도 입금을 확인할 수 없습니다.
		""")
	public ApiResponse<List<DepositPendingItem>> getDepositPendingList() {
		return ApiResponse.onSuccess("입금 대기 예약 목록을 조회했습니다.",
			adminReservationService.getDepositPendingList());
	}

	@PatchMapping("/{reservationId}/deposit-confirm")
	@Operation(summary = "예약금 입금 확인", description = """
		고객의 예약금 입금을 확인하고 사장님께 송금한 것으로 처리합니다. 예약은 송금 완료(DEPOSIT_CONFIRMED)가 됩니다.
		입금 대기가 아니거나 입금 기한이 지난 예약은 확인할 수 없습니다.
		""")
	public ApiResponse<Void> confirmDeposit(@PathVariable Long reservationId) {
		reservationService.confirmDeposit(reservationId);
		return ApiResponse.onSuccess("예약금 입금을 확인했습니다.");
	}
}
