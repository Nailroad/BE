package nailroad.domain.reservation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record ReservationCancelResponse(
	@Schema(description = "취소한 예약 ID", example = "1") Long reservationId,
	@Schema(description = "예약금을 환불받는지. 입금 확인 후 환불 기한(시술 2일 전 23:59) 전에 취소하면 true입니다.")
	boolean refundable
) {
}
