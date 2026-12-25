package nailroad.domain.admin.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;

public final class AdminEstimateQueryResponse {

	private AdminEstimateQueryResponse() {
	}

	@Schema(name = "AdminEstimateList")
	public record ListResponse(List<Item> items, int size, boolean hasNext, Long nextCursor) {
	}

	@Schema(name = "AdminEstimateItem")
	public record Item(
		Long estimateId,
		String customerName,
		@Schema(description = "요청일") LocalDateTime createdAt,
		CustomerEstimateStatus status,
		@Schema(description = "사장님이 답한(견적 제안, 시술 불가) 샵 수") int answeredShopCount,
		@Schema(description = "요청받은 샵 수") int requestedShopCount
	) {
	}

	@Schema(name = "AdminEstimateDetail")
	public record Detail(
		Long estimateId,
		CustomerEstimateStatus status,
		@Schema(description = "견적 이미지 조회 URL") String imageUrl,
		String customerName,
		@Schema(description = "요청일") LocalDateTime createdAt,
		@Schema(description = "희망 지역. 지정샵 요청이면 그 샵 이름") String region,
		Boolean extensionRequired,
		@Schema(description = "연장 개수. 연장이 필요 없으면 null") Integer extensionCount,
		RemovalType removalType,
		@Schema(description = "제거 항목. GEL(젤 제거), EXTENSION(연장 제거). 제거가 필요 없으면 빈 목록") List<RemovalItem> removalItems,
		List<LocalDate> preferredDates,
		@Schema(description = "샵별 견적 요청 현황") List<ShopAnswer> shops
	) {
	}

	@Schema(name = "AdminEstimateShopAnswer")
	public record ShopAnswer(
		String shopName,
		AnswerStatus status,
		@Schema(description = "제안 금액. 견적서를 보낸 샵만 있습니다.") Integer price,
		@Schema(description = "소요 시간(분). 견적서를 보낸 샵만 있습니다.") Integer durationTimes
	) {
	}

	/** 샵별 응답 상태. 견적서를 보낸 샵은 이후 만료돼도 응답 완료다. */
	@Schema(name = "AdminEstimateAnswerStatus",
		description = "ANSWERED 응답 완료, PENDING 응답 대기, DECLINED 시술 불가, EXPIRED 만료")
	public enum AnswerStatus {
		ANSWERED, PENDING, DECLINED, EXPIRED
	}
}
