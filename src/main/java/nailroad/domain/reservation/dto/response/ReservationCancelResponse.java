package nailroad.domain.reservation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record ReservationCancelResponse(
	@Schema(description = "취소한 예약 ID", example = "1") Long reservationId,
	@Schema(description = "입금한 예약금을 환불받을 수 있는지. 입금 확인 후 시술 2일 전 23:59가 지나 취소하면 false입니다.")
	boolean refundable
) {
}
