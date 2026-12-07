package nailroad.domain.estimate.dto;

import java.time.LocalDateTime;

/** @param requestedShopCount 견적이 전송된 샵 수. 지정샵 요청은 항상 1 */
public record EstimateCreateResponse(Long estimateId, LocalDateTime expiresAt, int requestedShopCount) {
}
