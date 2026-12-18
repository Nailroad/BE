package nailroad.domain.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

public final class AdminReservationQueryResponse {

	private AdminReservationQueryResponse() {
	}

	@Schema(name = "AdminDepositItem")
	public record DepositItem(
		Long reservationId,
		String customerName,
		String shopName,
		@Schema(description = "초기 입점샵이면 true. 송금 수수료를 받지 않습니다.") boolean earlyPartner,
		@Schema(description = "사장님 정산 계좌 은행명") String bankName,
		@Schema(description = "사장님 정산 계좌번호 (숫자만)") String accountNumber,
		@Schema(description = "사장님 정산 계좌 예금주") String accountHolder,
		@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
		@Schema(description = "예약금(원)") int depositPrice,
		@Schema(description = "입금 기한. 이 시각부터는 입금을 확인할 수 없습니다.") LocalDateTime depositDueAt,
		@Schema(description = "수수료(원). 입금 대기는 송금할 때 뺄 수수료입니다.") int feePrice,
		@Schema(description = "정산액(원). 예약금에서 수수료를 뺀, 사장님께 송금할 금액입니다.") int paymentPrice,
		@Schema(description = "입금 확인과 송금을 마친 시각. 입금 대기는 null입니다.") LocalDateTime paidAt
	) {
	}
}
