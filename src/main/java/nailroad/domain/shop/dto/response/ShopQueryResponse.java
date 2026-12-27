package nailroad.domain.shop.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.entity.Shop.ShopEvent;
import nailroad.domain.shop.entity.ShopPrice;
import nailroad.domain.shop.enums.ShopFacility;
import nailroad.domain.shop.enums.ShopStatus;

public final class ShopQueryResponse {

	private ShopQueryResponse() {
	}

	@Schema(name = "ShopListResponse")
	public record ListResponse(
		List<Item> items,
		int size,
		boolean hasNext,
		@Schema(description = "다음 페이지 요청의 cursor에 전달할 마지막 샵 ID") Long nextCursor
	) {

		@Schema(name = "ShopListItem")
		public record Item(
			Long shopId,
			String shopName,
			String shopAddress,
			BigDecimal latitude,
			BigDecimal longitude,
			ShopStatus status,
			List<String> imageUrls,
			Double averageRating,
			long reviewCount,
			boolean isLiked
		) {
		}
	}

	@Schema(name = "ShopDetailResponse")
	public record DetailResponse(
		Long shopId,
		String shopName,
		String shopPhone,
		String shopAddress,
		String detailAddress,
		BigDecimal latitude,
		BigDecimal longitude,
		String location,
		ShopStatus status,
		Map<DayOfWeek, DayHours> businessHours,
		List<ShopFacility> facilities,
		List<String> imageUrls,
		String introduction,
		List<ShopEvent> events,
		List<Price> prices,
		@Schema(description = "디자이너 목록 (등록순)") List<DesignerResponse> designers,
		Double averageRating,
		long reviewCount,
		@Schema(description = "찜 수") long likeCount,
		boolean isLiked
	) {

		public record Price(Long shopPriceId, String serviceName, Integer servicePrice) {

			public static Price from(ShopPrice price) {
				return new Price(price.getId(), price.getServiceName(), price.getServicePrice());
			}
		}
	}
}
