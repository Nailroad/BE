package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.request.ReservationCancelRequest;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ReservationDetail;
import nailroad.domain.admin.enums.AdminReservationTab;
import nailroad.domain.admin.service.AdminReservationService;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.global.response.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/reservations")
@Tag(name = "Admin Management", description = "관리자 관리 탭 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminReservationController {

	private final AdminReservationService adminReservationService;
	private final ReservationService reservationService;

	@GetMapping
	@Operation(summary = "예약 내역 목록 조회", description = """
		모든 예약을 최근에 신청한 순서로 조회합니다.
		탭은 REQUESTED(승인 대기), CONFIRM_PENDING(확정 대기), CONFIRMED(예약 확정), CLOSED(예약 종료)이고, 비우면 전체입니다.
		""")
	public ApiResponse<ListResponse> getList(
		@Parameter(description = "탭. 비우면 전체") @RequestParam(required = false) AdminReservationTab status,
		@Parameter(description = "이전 응답의 nextCursor. 첫 페이지는 비워 둡니다.") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 개수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("예약 내역을 조회했습니다.", adminReservationService.getList(status, cursor, size));
	}

	@GetMapping("/{reservationId}")
	@Operation(summary = "예약 내역 상세 조회", description = "예약의 고객, 샵, 시술 정보, 견적 요청 내용과 입금, 송금, 취소 기록을 조회합니다.")
	public ApiResponse<ReservationDetail> getDetail(@PathVariable Long reservationId) {
		return ApiResponse.onSuccess("예약 내역 상세를 조회했습니다.", adminReservationService.getDetail(reservationId));
	}

	@PatchMapping("/{reservationId}/cancel")
	@Operation(summary = "예약 취소", description = """
		예약 대기, 입금 대기, 송금 완료, 예약 확정 상태에서 시술 시작 시각 전까지 취소할 수 있습니다. 아니면 409를 반환합니다.
		취소 사유는 선택(최대 100자)이며, 요청 본문 없이 보내도 됩니다. 고객과 사장님 모두에게 취소 알림이 갑니다.
		""")
	public ApiResponse<Void> cancel(
		@PathVariable Long reservationId,
		@Valid @RequestBody(required = false) ReservationCancelRequest request
	) {
		reservationService.cancelByAdmin(reservationId, request == null ? null : request.reason());
		return ApiResponse.onSuccess("예약을 취소했습니다.");
	}
}
