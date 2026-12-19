package nailroad.domain.reservation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record ReservationCancelResponse(
	@Schema(description = "취소한 예약 ID", example = "1") Long reservationId,
	@Schema(description = "환불이 접수됐는지. 환불 계좌를 보내 취소하면 true입니다.")
	boolean refundable
) {
}
