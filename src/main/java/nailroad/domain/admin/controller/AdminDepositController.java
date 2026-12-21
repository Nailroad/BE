package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.DepositItem;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.RefundItem;
import nailroad.domain.admin.service.AdminReservationService;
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
@Tag(name = "Admin Deposit", description = "관리자 예약금 탭 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminDepositController {

	private final AdminReservationService adminReservationService;
	private final ReservationService reservationService;

	@GetMapping("/deposits")
	@Operation(summary = "예약금 목록 조회", description = """
		입금 대기(DEPOSIT_PENDING) 예약을 입금 기한이 가까운 순으로 먼저, 그 뒤에 확인 완료 예약을 최근 송금순으로 조회합니다.
		paidAt이 null이면 입금 대기, 있으면 확인 완료입니다. 입금 대기의 정산액은 사장님께 송금할 금액입니다.
		입금 기한이 지난 예약은 몇 분 안에 자동 취소되며, 그 전에도 입금을 확인할 수 없습니다.
		""")
	public ApiResponse<List<DepositItem>> getDepositList() {
		return ApiResponse.onSuccess("예약금 목록을 조회했습니다.",
			adminReservationService.getDepositList());
	}

	@PatchMapping("/{reservationId}/deposit-confirm")
	@Operation(summary = "예약금 입금 확인", description = """
		고객의 예약금 입금을 확인하고, 사장님께 정산액(예약금에서 수수료를 뺀 금액)을 송금한 뒤 호출합니다.
		예약은 송금 완료(DEPOSIT_CONFIRMED)가 되고 수수료(초기 입점샵 0원, 그 외 100원), 정산액, 송금 시각이 기록됩니다.
		입금 대기가 아니거나 입금 기한이 지난 예약은 확인할 수 없습니다.
		""")
	public ApiResponse<Void> confirmDeposit(@PathVariable Long reservationId) {
		reservationService.confirmDeposit(reservationId);
		return ApiResponse.onSuccess("예약금 입금을 확인했습니다.");
	}

	@GetMapping("/refunds")
	@Operation(summary = "환불 목록 조회", description = """
		환불 대기(먼저 취소한 순), 입금 확인 필요(최근 취소순), 환불 완료(최근 환불순) 순으로 조회합니다.
		refundedAt이 있으면 환불 완료, 없으면 depositVerified가 true일 때 환불 대기, false일 때 입금 확인 필요입니다.
		입금 확인 필요는 최근 30일 안에 입금 대기 중 취소된 예약이며, 통장에 입금 내역이 있을 때만 환불합니다.
		환불 계좌가 없으면 고객 전화번호로 연락해 확인합니다.
		""")
	public ApiResponse<List<RefundItem>> getRefundList() {
		return ApiResponse.onSuccess("환불 목록을 조회했습니다.", adminReservationService.getRefundList());
	}

	@PatchMapping("/{reservationId}/refund-complete")
	@Operation(summary = "환불 완료 처리", description = "고객에게 예약금을 돌려준 뒤 호출합니다. 저장된 환불 계좌는 지워집니다. 환불 대기나 입금 확인 필요인 예약이 아니면 409를 반환합니다.")
	public ApiResponse<Void> completeRefund(@PathVariable Long reservationId) {
		reservationService.completeRefund(reservationId);
		return ApiResponse.onSuccess("환불을 완료 처리했습니다.");
	}
}
