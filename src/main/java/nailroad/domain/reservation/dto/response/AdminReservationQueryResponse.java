package nailroad.domain.reservation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

public final class AdminReservationQueryResponse {

	private AdminReservationQueryResponse() {
	}

	@Schema(name = "AdminDepositPendingItem")
	public record DepositPendingItem(
		Long reservationId,
		String customerName,
		String shopName,
		@Schema(description = "초기 입점샵이면 true. 송금 수수료를 받지 않습니다.") boolean earlyPartner,
		@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
		@Schema(description = "예약금(원)") int depositPrice,
		@Schema(description = "입금 기한. 이 시각부터는 입금을 확인할 수 없습니다.") LocalDateTime depositDueAt
	) {
	}
}
