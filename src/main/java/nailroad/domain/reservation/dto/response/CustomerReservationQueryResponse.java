package nailroad.domain.reservation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.RefundAccountRequirement;
import nailroad.domain.reservation.enums.ReservationStatus;

public final class CustomerReservationQueryResponse {

	private CustomerReservationQueryResponse() {
	}

	@Schema(name = "CustomerReservationDeposit", description = "입금 대기(DEPOSIT_PENDING)일 때만 내려주는 예약금 정보")
	public record Deposit(
		@Schema(description = "예약금(원)") Integer price,
		@Schema(description = "입금 기한") LocalDateTime dueAt,
		String bankName,
		String accountNumber,
		String accountHolder
	) {
	}

	@Schema(name = "CustomerReservationCurrentResponse")
	public record CurrentResponse(
		Long reservationId,
		ReservationStatus status,
		String shopName,
		@Schema(description = "견적을 요청한 이미지") String imageUrl,
		@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
		@Schema(description = "예상 소요 시간(분)") Integer durationMinutes,
		@Schema(description = "입금 대기가 아니면 null") Deposit deposit
	) {
	}

	@Schema(name = "CustomerReservationPastListResponse")
	public record PastListResponse(
		List<Item> items,
		int size,
		boolean hasNext,
		@Schema(description = "다음 페이지 요청의 cursor에 전달할 마지막 예약 ID. 마지막 페이지면 null") Long nextCursor
	) {

		@Schema(name = "CustomerReservationPastItem")
		public record Item(
			Long reservationId,
			@Schema(description = "시술이 끝난 예약은 COMPLETED. 리뷰 쓰기 버튼은 COMPLETED일 때 보여줍니다.")
			ReservationStatus status,
			String shopName,
			String shopAddress,
			@Schema(description = "견적을 요청한 이미지") String imageUrl,
			@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
			@Schema(description = "가격(원)") Integer price
		) {
		}
	}

	@Schema(name = "CustomerReservationDetailResponse")
	public record DetailResponse(
		Long reservationId,
		ReservationStatus status,
		String shopName,
		@Schema(description = "견적을 요청한 이미지") String imageUrl,
		@Schema(description = "연장 여부") Boolean extensionRequired,
		@Schema(description = "제거 여부 (NONE: 제거 없음, SAME_SALON: 자샵 제거, DIFFERENT_SALON: 타샵 제거)")
		RemovalType removalType,
		@Schema(description = "시술 참고사항") String customerRequest,
		@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
		@Schema(description = "예상 소요 시간(분)") Integer durationMinutes,
		@Schema(description = "입금 대기가 아니면 null") Deposit deposit,
		@Schema(description = "취소한 주체 (CUSTOMER: 고객, OWNER: 사장님, ADMIN: 운영팀, SYSTEM: 자동 취소). 취소된 예약이 아니면 null")
		CancelledBy cancelledBy,
		@Schema(description = "취소 사유. 없으면 null") String cancelReason,
		@Schema(description = "지금 취소할 때 환불 계좌를 받아야 하는지 (NONE: 받지 않음, OPTIONAL: 이미 입금한 고객만 입력, REQUIRED: 필수)")
		RefundAccountRequirement refundAccountRequirement
	) {
	}
}
