package nailroad.domain.estimate.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

public record EstimateCreateResponse(
	Long estimateId,
	LocalDateTime expiresAt,
	@Schema(description = "견적이 실제로 전송된 샵 수. 지정샵 요청은 항상 1", example = "7")
	int requestedShopCount
) {
}
