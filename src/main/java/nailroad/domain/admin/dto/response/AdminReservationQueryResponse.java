package nailroad.domain.admin.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.ReservationStatus;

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

	@Schema(name = "AdminRefundItem")
	public record RefundItem(
		Long reservationId,
		String customerName,
		@Schema(description = "고객 전화번호. 환불 계좌가 없으면 이 번호로 연락해 확인합니다.") String customerPhone,
		String shopName,
		@Schema(description = "사장님이 최종 확정한 예약이면 true") boolean confirmed,
		@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
		@Schema(description = "취소 시각") LocalDateTime cancelledAt,
		@Schema(description = "취소 사유. 고객 취소는 항상 '고객 개인 사정'이고, 사유 없이 취소한 관리자 취소는 null입니다.")
		String cancelReason,
		@Schema(description = "환불 기준", example = "시술 2일 전까지 취소")
		String refundBasis,
		@Schema(description = "운영팀이 입금을 확인한 예약이면 true. false면 실제로 입금됐는지 통장에서 확인한 뒤 환불합니다.")
		boolean depositVerified,
		@Schema(description = "예약금(원)") int depositPrice,
		@Schema(description = "환불 금액(원)") int refundPrice,
		@Schema(description = "환불 계좌 은행명. 환불 대기 중인 고객 취소만 있고, 나머지는 null입니다.") String bankName,
		@Schema(description = "환불 계좌번호 (숫자만)") String accountNumber,
		@Schema(description = "환불 계좌 예금주") String accountHolder,
		@Schema(description = "환불을 마친 시각. 환불 대기는 null입니다.") LocalDateTime refundedAt
	) {
	}

	@Schema(name = "AdminReservationList")
	public record ListResponse(List<ReservationItem> items, int size, boolean hasNext, Long nextCursor) {
	}

	@Schema(name = "AdminReservationItem")
	public record ReservationItem(
		Long reservationId,
		String customerName,
		String shopName,
		@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
		@Schema(description = "견적 금액(원)") Integer price,
		ReservationStatus status
	) {
	}

	@Schema(name = "AdminReservationDetail")
	public record ReservationDetail(
		Long reservationId,
		ReservationStatus status,
		String customerName,
		String customerPhone,
		String shopName,
		String shopPhone,
		String designerName,
		@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
		@Schema(description = "견적 금액(원)") Integer price,
		@Schema(description = "소요 시간(분)") Integer durationTimes,
		Long estimateId,
		@Schema(description = "고객이 견적을 요청한 이미지") String imageUrl,
		@Schema(description = "연장 여부") Boolean extensionRequired,
		@Schema(description = "연장 개수. 연장이 필요 없으면 null") Integer extensionCount,
		@Schema(description = "제거 여부 (NONE: 제거 없음, SAME_SALON: 자샵 제거, DIFFERENT_SALON: 타샵 제거)")
		RemovalType removalType,
		@Schema(description = "제거 항목. GEL(젤 제거), EXTENSION(연장 제거). 제거가 필요 없으면 빈 목록") List<RemovalItem> removalItems,
		@Schema(description = "시술 참고사항") String customerRequest,
		@Schema(description = "예약금 입금, 송금 기록. 사장님이 승인하기 전에 끝난 예약은 null입니다.") Payment payment,
		@Schema(description = "취소 주체. 취소되지 않았으면 null입니다.") CancelledBy cancelledBy,
		@Schema(description = "취소 사유") String cancelReason,
		@Schema(description = "사장님이 거절한 예약 불가 사유") String rejectReason
	) {
	}

	@Schema(name = "AdminReservationPayment")
	public record Payment(
		@Schema(description = "예약금 입금 확인 시각. 확인 전이면 null입니다.") LocalDateTime depositVerifiedAt,
		@Schema(description = "수수료(원)") Integer feePrice,
		@Schema(description = "정산액(원). 예약금에서 수수료를 뺀 금액입니다.") Integer paymentPrice,
		@Schema(description = "사장님께 송금한 시각") LocalDateTime paidAt
	) {
	}
}
