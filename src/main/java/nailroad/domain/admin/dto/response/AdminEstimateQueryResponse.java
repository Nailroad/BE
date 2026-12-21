package nailroad.domain.admin.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;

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

	/** 샵별 응답 상태. 견적서를 보낸 샵은 이후 만료돼도 응답 완료다. */
	@Schema(name = "AdminEstimateAnswerStatus",
		description = "ANSWERED 응답 완료, PENDING 응답 대기, DECLINED 시술 불가, EXPIRED 만료")
	public enum AnswerStatus {
		ANSWERED, PENDING, DECLINED, EXPIRED
	}
}
