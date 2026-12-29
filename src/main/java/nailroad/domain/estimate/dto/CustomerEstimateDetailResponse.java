package nailroad.domain.estimate.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.enums.SlotTimeType;

@Schema(name = "CustomerEstimateDetailResponse")
public record CustomerEstimateDetailResponse(
	Long estimateId,
	@Schema(description = """
		견적 상태. RESERVED(예약 완료), ARRIVED(견적 도착), REQUESTED(견적 요청), DECLINED(견적 거절), EXPIRED(견적 만료)
		""") CustomerEstimateStatus status,
	@Schema(description = "견적 이미지 URL") String imageUrl,
	@Schema(description = "요청 유형. SINGLE(지정샵), REGION(여러 샵)") EstimateRequestType requestType,
	@Schema(description = "여러 샵 요청에서 고객이 고른 위치", example = "홍대입구역") String location,
	@Schema(description = "여러 샵 요청의 검색 반경(km). 지정샵 요청이면 null", example = "1.5") Double radiusKm,
	@Schema(description = "지정샵 요청이면 요청한 샵 이름. 여러 샵 요청이면 null", example = "손샘물") String shopName,
	@Schema(description = "연장 여부") Boolean extensionRequired,
	@Schema(description = "연장 개수. 연장이 필요 없으면 null") Integer extensionCount,
	@Schema(description = "제거 여부. NONE(없음), SAME_SALON(자샵 제거), DIFFERENT_SALON(타샵 제거)")
	RemovalType removalType,
	@Schema(description = "제거 항목. GEL(젤 제거), EXTENSION(연장 제거). 제거가 필요 없으면 빈 목록") List<RemovalItem> removalItems,
	@Schema(description = "시술 참고사항") String customerRequest,
	@Schema(description = "희망 일정 (날짜, 시작 시각 순). 같은 날짜가 여러 번 나올 수 있습니다.") List<PreferredSlot> preferredSlots,
	@Schema(description = "견적 요청 시각") LocalDateTime requestedAt,
	@Schema(description = "요청을 받은 샵별 답변 (응답 ID 순)") List<ShopAnswer> answers
) {

	@Schema(name = "CustomerEstimateShopAnswer")
	public record ShopAnswer(
		Long estimateResponseId,
		Long shopId,
		String shopName,
		@Schema(description = "샵 대표 이미지 URL") String shopImageUrl,
		@Schema(description = "화면 표시용 상태. 만료 시각이 지난 답변 대기·견적 도착은 EXPIRED로 내려갑니다.")
		EstimateResponseStatus status,
		@Schema(description = "답변 대기면 샵의 답변 마감, 견적 도착이면 예약 신청 마감") LocalDateTime expiresAt,
		@Schema(description = "시술 불가(DECLINED)일 때 샵이 남긴 사유. 예약을 거절한 견적이면 null") String declineReason,
		@Schema(description = "샵이 보낸 견적서. 아직 없으면 null") Proposal proposal
	) {
	}

	@Schema(name = "CustomerEstimateProposal")
	public record Proposal(
		@Schema(description = "제안 가격(원)", example = "68000") Integer price,
		@Schema(description = "샵의 첫 방문 할인을 적용한 예상가(원). 첫 방문 할인이 없으면 null", example = "61200")
		Integer firstVisitPrice,
		@Schema(description = "예상 소요 시간(분)", example = "90") Integer durationMinutes,
		@Schema(description = "사장님 메모") String shopNote,
		@Schema(description = "견적서를 보낸 시각") LocalDateTime respondedAt,
		@Schema(description = "예약 가능 일정 (시작 시각 순). 같은 날짜가 여러 번 나올 수 있습니다. "
			+ "예약 신청에 estimateScheduleId와 startTimes 중 하나를 보냅니다.")
		List<Schedule> schedules
	) {
	}

	@Schema(name = "CustomerEstimateProposalSchedule")
	public record Schedule(
		@Schema(description = "예약 신청(POST /api/v1/reservations)의 estimateScheduleId") Long estimateScheduleId,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate date,
		@Schema(description = "ANY(시간 무관)면 시작·종료 시간이 그날 영업시간입니다. RANGE는 시간 지정입니다.")
		SlotTimeType timeType,
		@Schema(type = "string", example = "12:00") @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm")
		LocalTime startTime,
		@Schema(type = "string", example = "15:00") @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm")
		LocalTime endTime,
		Long designerId,
		@Schema(description = "디자이너 이름", example = "서연") String designerName,
		@Schema(description = "지금 예약 신청에 쓸 수 있는 시작 시각(30분 단위, 소요 시간이 일정 안에 끝나는 시각). "
			+ "오늘·지난 날짜 일정이나 만료된 견적서면 빈 목록입니다(당일 예약은 전화로만 받습니다). "
			+ "다른 고객이 먼저 신청한 시간은 빠지지 않으며, 신청할 때 다시 확인합니다.", example = "[\"12:00\", \"12:30\"]")
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm") List<LocalTime> startTimes
	) {
	}
}
