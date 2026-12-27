package nailroad.domain.reservation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.ReservationStatus;

public final class OwnerReservationQueryResponse {

	private OwnerReservationQueryResponse() {
	}

	@Schema(name = "OwnerReservationListResponse")
	public record ListResponse(
		List<Item> items,
		int size,
		boolean hasNext,
		@Schema(description = "다음 페이지 요청의 cursor에 전달할 마지막 예약 ID. 마지막 페이지면 null") Long nextCursor,
		@Schema(description = "고른 상태의 전체 예약 수. 다음 페이지를 조회해도 같은 기준으로 셉니다.") long totalCount
	) {

		@Schema(name = "OwnerReservationListItem")
		public record Item(
			Long reservationId,
			@Schema(description = "예약 상태. 거절(REJECTED)·취소(CANCELLED, CANCELLED_UNPAID)는 화면에서 취소/거절로 묶어 보여줍니다.")
			ReservationStatus status,
			String customerName,
			@Schema(description = "고객이 견적을 요청한 이미지") String imageUrl,
			@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
			@Schema(description = "예약 상태가 마지막으로 바뀐 시각. \"10분 전\" 표시에 사용합니다.") LocalDateTime updatedAt
		) {
		}
	}

	@Schema(name = "OwnerReservationDetailResponse")
	public record DetailResponse(
		Long reservationId,
		ReservationStatus status,
		String customerName,
		@Schema(description = "고객 전화번호. 예약 확정(CONFIRMED) 상태가 아니면 null") String customerPhone,
		@Schema(description = "고객이 견적을 요청한 이미지") String imageUrl,
		@Schema(description = "연장 여부") Boolean extensionRequired,
		@Schema(description = "연장 개수. 연장이 필요 없으면 null") Integer extensionCount,
		@Schema(description = "제거 여부 (NONE: 제거 없음, SAME_SALON: 자샵 제거, DIFFERENT_SALON: 타샵 제거)")
		RemovalType removalType,
		@Schema(description = "제거 항목. GEL(젤 제거), EXTENSION(연장 제거). 제거가 필요 없으면 빈 목록") List<RemovalItem> removalItems,
		@Schema(description = "시술 시작 시각") LocalDateTime startsAt,
		String designerName,
		@Schema(description = "예상 가격(원)") Integer price,
		@Schema(description = "예상 소요 시간(분)") Integer durationMinutes,
		@Schema(description = "시술 참고사항") String customerRequest,
		@Schema(description = "입금 기한. 입금 대기(DEPOSIT_PENDING) 상태가 아니면 null") LocalDateTime depositDueAt,
		@Schema(description = "취소한 주체 (CUSTOMER: 고객, OWNER: 사장님, ADMIN: 운영팀, SYSTEM: 자동 취소). 취소된 예약이 아니면 null")
		CancelledBy cancelledBy,
		@Schema(description = "취소 사유. 없으면 null") String cancelReason
	) {
	}
}
