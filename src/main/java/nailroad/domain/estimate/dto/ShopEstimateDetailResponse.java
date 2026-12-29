package nailroad.domain.estimate.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.enums.SlotTimeType;

@Schema(name = "ShopEstimateDetailResponse")
public record ShopEstimateDetailResponse(
	@Schema(description = "이 샵이 받은 견적 응답 ID") Long estimateResponseId,
	Long estimateId,
	@Schema(description = "화면 표시용 상태. 만료 시각이 지난 응답 대기·응답 완료는 EXPIRED로 내려갑니다.")
	EstimateResponseStatus status,
	@Schema(description = "고객 이름", example = "김서영") String customerName,
	@Schema(description = "견적 이미지 URL") String imageUrl,
	@Schema(description = "요청 유형. SINGLE(지정샵), REGION(여러 샵)") EstimateRequestType requestType,
	@Schema(description = "연장 여부") Boolean extensionRequired,
	@Schema(description = "연장 개수. 연장이 필요 없으면 null") Integer extensionCount,
	@Schema(description = "제거 여부. NONE(없음), SAME_SALON(자샵 제거), DIFFERENT_SALON(타샵 제거)")
	RemovalType removalType,
	@Schema(description = "제거 항목. GEL(젤 제거), EXTENSION(연장 제거). 제거가 필요 없으면 빈 목록") List<RemovalItem> removalItems,
	@Schema(description = "시술 참고사항") String customerRequest,
	@Schema(description = "고객 희망 일정 (날짜, 시작 시각 순). 같은 날짜가 여러 번 나올 수 있습니다. "
		+ "ANY면 시간 무관, RANGE면 시작·종료 시간이 있습니다.")
	List<PreferredSlot> preferredSlots,
	@Schema(description = "견적 요청 시각") LocalDateTime requestedAt,
	@Schema(description = "이 응답의 만료 시각. 응답 대기면 답변 마감, 응답 완료면 고객 선택 마감입니다.")
	LocalDateTime expiresAt,
	@Schema(description = "시술 불가 사유. 시술 불가로 답변했을 때만 있습니다.") String declineReason,
	@Schema(description = "보낸 견적서. 견적서를 보내기 전이면 null입니다.") Proposal proposal
) {

	@Schema(name = "ShopEstimateProposal")
	public record Proposal(
		@Schema(description = "최종 제안 가격(원)", example = "68000") Integer price,
		@Schema(description = "예상 소요 시간(분)", example = "90") Integer durationMinutes,
		@Schema(description = "사장님 메모") String shopNote,
		@Schema(description = "견적서를 보낸 시각") LocalDateTime respondedAt,
		@Schema(description = "예약 가능 일정 (시작 시각 순). 같은 날짜가 여러 번 나올 수 있습니다.") List<Schedule> schedules
	) {
	}

	@Schema(name = "ShopEstimateProposalSchedule")
	public record Schedule(
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate date,
		@Schema(description = "ANY(시간 무관)면 시작·종료 시간이 그날 영업시간입니다. RANGE는 시간 지정입니다.")
		SlotTimeType timeType,
		@Schema(type = "string", example = "12:00") @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm")
		LocalTime startTime,
		@Schema(type = "string", example = "15:00") @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm")
		LocalTime endTime,
		Long designerId,
		@Schema(description = "디자이너 이름", example = "서연") String designerName
	) {
	}
}
