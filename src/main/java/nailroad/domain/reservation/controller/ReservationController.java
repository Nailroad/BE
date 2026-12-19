package nailroad.domain.reservation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.reservation.dto.request.RefundAccountRequest;
import nailroad.domain.reservation.dto.request.ReservationCreateRequest;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.CurrentResponse;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.PastListResponse;
import nailroad.domain.reservation.dto.response.ReservationCancelResponse;
import nailroad.domain.reservation.dto.response.ReservationCreateResponse;
import nailroad.domain.reservation.service.CustomerReservationService;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.domain.user.entity.User;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/reservations")
@Tag(name = "Reservation", description = "예약 API")
public class ReservationController {

	private final ReservationService reservationService;
	private final CustomerReservationService customerReservationService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "예약 신청", description = """
		견적 상세에서 고른 일정(estimateScheduleId)과 시술 시작 시각(startsAt)으로 예약을 신청합니다.
		시작 시각은 30분 단위이며, 시작부터 시작 + 견적 소요 시간까지가 그 일정의 시작~종료 안에 있어야 합니다.
		예: 일정이 12:00~15:00이고 소요 시간이 90분이면 12:00~13:30 사이에서 고를 수 있습니다.
		당일 예약은 전화로만 받으므로 내일 이후 날짜만 신청할 수 있고, 사장님이 견적을 보낸 지 24시간이 지나면 신청할 수 없습니다.
		고객은 진행 중인 예약을 하나만 가질 수 있습니다. 확정된 예약은 시술이 끝나 시술 완료(COMPLETED)가 되면 끝난 것으로 봅니다.
		신청해도 다른 견적은 그대로 남고, 예약이 취소되면 유효기간이 남은 견적으로 다시 신청할 수 있습니다.
		샵이 예약을 거절한 견적으로는 다시 신청할 수 없습니다.
		같은 디자이너의 겹치는 시간에 다른 고객의 예약(거절·취소 제외)이 있으면 신청할 수 없습니다. 끝나는 시각에 맞닿는 것은 괜찮습니다.
		""")
	public ApiResponse<ReservationCreateResponse> request(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Valid @RequestBody ReservationCreateRequest request
	) {
		return ApiResponse.onCreated(reservationService.request(user.getId(), request));
	}

	@GetMapping("/current")
	@Operation(summary = "진행 중인 예약 조회", description = """
		매칭 > 예약 탭 위쪽 카드에 보여줄 진행 중인 예약을 조회합니다. 고객은 진행 중인 예약을 하나만 가지며, 없으면 result가 null입니다.
		확정된 예약은 시술이 끝나면 시술 완료(COMPLETED)로 바뀌어 지난 예약으로 내려갑니다.
		입금 대기(DEPOSIT_PENDING)일 때만 예약금/입금 기한/입금 계좌(deposit)를 함께 내려줍니다.
		""")
	public ApiResponse<CurrentResponse> getCurrent(@Parameter(hidden = true) @AuthenticationPrincipal User user) {
		return ApiResponse.onSuccess("진행 중인 예약을 조회했습니다.", customerReservationService.getCurrent(user.getId()));
	}

	@GetMapping("/past")
	@Operation(summary = "지난 예약 목록 조회", description = """
		시술이 끝난 예약(COMPLETED)과 거절/취소된 예약을 최근에 신청한 순서로 조회합니다.
		다음 페이지는 응답의 nextCursor(마지막 예약 ID)를 cursor에 담아 요청합니다. nextCursor가 null이면 마지막 페이지입니다.
		""")
	public ApiResponse<PastListResponse> getPast(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Parameter(description = "이전 응답의 nextCursor에 담긴 마지막 예약 ID. 첫 페이지는 비워 둡니다.") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 예약 수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("지난 예약 목록을 조회했습니다.",
			customerReservationService.getPast(user.getId(), cursor, size));
	}

	@PatchMapping("/{reservationId}/cancel")
	@Operation(summary = "예약 취소", description = """
		내 예약을 취소합니다.
		예약 대기, 입금 대기, 송금 완료, 예약 확정 상태에서 시술 시작 시각 전까지 취소할 수 있습니다.
		환불 계좌는 예약 상세의 refundAccountRequirement에 맞춰 보냅니다. 받지 않는 경우(NONE)에는 요청 본문 없이 호출합니다.
		필수인데 없으면 400, 환불 대상이 아닌데 보내면 409를 반환하고 취소하지 않습니다.
		refundable은 환불이 접수됐는지입니다. 환불 계좌를 보내 취소하면 true입니다.
		""")
	public ApiResponse<ReservationCancelResponse> cancel(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long reservationId,
		@Valid @RequestBody(required = false) RefundAccountRequest refundAccount
	) {
		return ApiResponse.onSuccess("예약을 취소했습니다.",
			reservationService.cancel(user.getId(), reservationId, refundAccount));
	}

	@GetMapping("/{reservationId}")
	@Operation(summary = "예약 상세 조회", description = """
		내 예약의 상세를 조회합니다. 다른 고객의 예약이면 찾을 수 없다고 응답합니다.
		입금 대기(DEPOSIT_PENDING)일 때만 예약금/입금 기한/입금 계좌(deposit)를 함께 내려줍니다.
		""")
	public ApiResponse<DetailResponse> getDetail(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long reservationId
	) {
		return ApiResponse.onSuccess("예약 상세를 조회했습니다.",
			customerReservationService.getDetail(user.getId(), reservationId));
	}
}
