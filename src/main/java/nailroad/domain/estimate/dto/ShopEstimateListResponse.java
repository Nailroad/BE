package nailroad.domain.estimate.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.EstimateResponseStatus;

@Schema(name = "ShopEstimateListResponse")
public record ShopEstimateListResponse(
	List<Item> items,
	int size,
	boolean hasNext,
	@Schema(description = "다음 페이지 요청의 cursor에 전달할 마지막 estimateResponseId") Long nextCursor
) {

	@Schema(name = "ShopEstimateListItem")
	public record Item(
		@Schema(description = "이 샵이 받은 견적 응답 ID. 상세 조회와 커서에 사용합니다.") Long estimateResponseId,
		Long estimateId,
		@Schema(description = "화면 표시용 상태. 만료 시각이 지난 응답 대기·응답 완료는 EXPIRED로 내려갑니다.")
		EstimateResponseStatus status,
		@Schema(description = "마스킹한 고객 이름", example = "김**") String customerName,
		@Schema(description = "견적 이미지 URL") String imageUrl,
		@Schema(description = "고객이 고른 희망 날짜 (중복 없이 오름차순)") List<LocalDate> preferredDates,
		@Schema(description = "견적 요청 시각") LocalDateTime requestedAt
	) {
	}
}
