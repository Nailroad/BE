package nailroad.domain.reservation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record ReservationCreateResponse(
	@Schema(description = "신청한 예약 ID", example = "1") Long reservationId
) {
}
