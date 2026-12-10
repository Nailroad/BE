package nailroad.domain.reservation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.reservation.dto.request.ReservationCreateRequest;
import nailroad.domain.reservation.dto.response.ReservationCreateResponse;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.domain.user.entity.User;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/reservations")
@Tag(name = "Reservation", description = "예약 API")
public class ReservationController {

	private final ReservationService reservationService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "예약 신청", description = """
		견적 상세에서 고른 일정(estimateScheduleId)과 시술 시작 시각(startsAt)으로 예약을 신청합니다.
		시작 시각은 30분 단위이며, 시작부터 시작 + 견적 소요 시간까지가 그 일정의 시작~종료 안에 있어야 합니다.
		예: 일정이 12:00~15:00이고 소요 시간이 90분이면 12:00~13:30 사이에서 고를 수 있습니다.
		당일 예약은 전화로만 받으므로 내일 이후 날짜만 신청할 수 있고, 사장님이 견적을 보낸 지 24시간이 지나면 신청할 수 없습니다.
		고객은 진행 중인 예약을 하나만 가질 수 있습니다. 확정된 예약은 시술 종료 시각이 지나면 끝난 것으로 봅니다.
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
}
