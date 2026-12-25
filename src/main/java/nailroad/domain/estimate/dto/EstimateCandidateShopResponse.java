package nailroad.domain.estimate.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import nailroad.domain.shop.entity.Shop.DayHours;

public record EstimateCandidateShopResponse(
	@Schema(description = "반경 안 견적 후보 샵. 가까운 순") List<Item> shops
) {

	@Schema(name = "EstimateCandidateShopItem")
	public record Item(
		Long shopId,
		String shopName,
		String shopAddress,
		BigDecimal latitude,
		BigDecimal longitude,
		@Schema(description = "선택 위치에서의 거리(km, 소수 둘째 자리)", example = "1.24") double distanceKm,
		List<String> imageUrls,
		@Schema(description = "요일별 영업시간. 고른 일정과 겹치는지 화면에서 표시할 때 쓴다.")
		Map<DayOfWeek, DayHours> businessHours,
		@Schema(description = "false면 이 샵에 진행 중인 요청이 이미 2건이라 지금은 보낼 수 없다.")
		boolean requestable
	) {
	}
}
