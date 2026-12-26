package nailroad.domain.estimate.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;
import nailroad.domain.estimate.enums.EstimateRequestType;

@Schema(name = "CustomerEstimateListResponse")
public record CustomerEstimateListResponse(
	List<Item> items,
	int size,
	boolean hasNext,
	@Schema(description = "다음 페이지 요청의 cursor에 전달할 마지막 estimateId") Long nextCursor
) {

	@Schema(name = "CustomerEstimateListItem")
	public record Item(
		@Schema(description = "견적 ID. 상세 조회와 커서에 사용합니다.") Long estimateId,
		@Schema(description = """
			견적 상태. RESERVED(예약 완료), ARRIVED(견적 도착), REQUESTED(견적 요청), DECLINED(견적 거절), EXPIRED(견적 만료)
			""") CustomerEstimateStatus status,
		@Schema(description = "견적 이미지 URL") String imageUrl,
		@Schema(description = "요청 유형. SINGLE(지정샵), REGION(여러 샵)") EstimateRequestType requestType,
		@Schema(description = "여러 샵 요청에서 고객이 고른 위치", example = "서대문구") String location,
		@Schema(description = "여러 샵 요청의 검색 반경(km). 지정샵 요청이면 null", example = "1.5") Double radiusKm,
		@Schema(description = "지정샵 요청이면 요청한 샵 이름. 여러 샵 요청이면 null", example = "손샘물") String shopName,
		@Schema(description = "견적 요청을 받은 샵 수", example = "5") int requestedShopCount,
		@Schema(description = "견적서를 보낸 샵 수. 고객이 고르지 않아 만료된 견적서도 셉니다.", example = "3") int proposalCount,
		@Schema(description = "고객이 고른 희망 날짜 (중복 없이 오름차순)") List<LocalDate> preferredDates,
		@Schema(description = "견적 요청 시각") LocalDateTime requestedAt
	) {
	}
}
