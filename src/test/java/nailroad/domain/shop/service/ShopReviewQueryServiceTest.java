package nailroad.domain.shop.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse.RatingCount;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.shop.repository.ShopReviewRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.Test;

class ShopReviewQueryServiceTest {

	private static final long SHOP_ID = 3L;

	private final ShopRepository shopRepository = mock(ShopRepository.class);
	private final ShopReviewRepository shopReviewRepository = mock(ShopReviewRepository.class);
	private final ShopReviewQueryService service = new ShopReviewQueryService(shopRepository, shopReviewRepository);

	// 별점별 리뷰 수를 5점부터 1점까지 채우고, 리뷰가 없는 별점은 0으로 내려주는지 확인합니다.
	@Test
	void summarizesRatingsFromFiveToOne() {
		givenPublicShop();
		when(shopReviewRepository.countByRating(SHOP_ID)).thenReturn(List.of(row(5f, 3), row(4f, 1)));

		ReviewSummaryResponse summary = service.getSummary(SHOP_ID);

		assertEquals(4, summary.totalCount());
		assertEquals(4.8, summary.averageRating());
		assertEquals(List.of(new RatingCount(5, 3), new RatingCount(4, 1), new RatingCount(3, 0),
			new RatingCount(2, 0), new RatingCount(1, 0)), summary.ratingCounts());
	}

	// 평균 별점을 소수 첫째 자리에서 반올림하는지 확인합니다. (5+4+4) / 3 = 4.333...
	@Test
	void roundsAverageToOneDecimal() {
		givenPublicShop();
		when(shopReviewRepository.countByRating(SHOP_ID)).thenReturn(List.of(row(5f, 1), row(4f, 2)));

		assertEquals(4.3, service.getSummary(SHOP_ID).averageRating());
	}

	// 예전에 소수로 저장된 별점은 평균에는 그대로 쓰고, 별점별 리뷰 수에서는 반올림한 칸에 넣는지 확인합니다.
	@Test
	void putsLegacyDecimalRatingIntoRoundedStar() {
		givenPublicShop();
		when(shopReviewRepository.countByRating(SHOP_ID)).thenReturn(List.of(row(4.5f, 2), row(3f, 2)));

		ReviewSummaryResponse summary = service.getSummary(SHOP_ID);

		assertEquals(3.8, summary.averageRating());
		assertEquals(new RatingCount(5, 2), summary.ratingCounts().getFirst());
		assertEquals(new RatingCount(3, 2), summary.ratingCounts().get(2));
	}

	// 소수 별점의 부동소수점 오차 때문에 반올림이 어긋나지 않는지 확인합니다. (4.1 + 4.2) / 2 = 4.15 → 4.2
	@Test
	void roundsAverageWithoutFloatError() {
		givenPublicShop();
		when(shopReviewRepository.countByRating(SHOP_ID)).thenReturn(List.of(row(4.1f, 1), row(4.2f, 1)));

		assertEquals(4.2, service.getSummary(SHOP_ID).averageRating());
	}

	// 리뷰가 없으면 전체 0개, 평균 0.0, 별점별 0개로 내려주는지 확인합니다.
	@Test
	void returnsZerosWhenNoReview() {
		givenPublicShop();
		when(shopReviewRepository.countByRating(SHOP_ID)).thenReturn(List.of());

		ReviewSummaryResponse summary = service.getSummary(SHOP_ID);

		assertEquals(0, summary.totalCount());
		assertEquals(0.0, summary.averageRating());
		assertEquals(5, summary.ratingCounts().size());
		summary.ratingCounts().forEach(ratingCount -> assertEquals(0, ratingCount.count()));
	}

	// 공개되지 않았거나 없는 샵이면 리뷰를 집계하지 않고 404를 내는지 확인합니다.
	@Test
	void rejectsShopNotPublic() {
		when(shopRepository.findPublicShop(SHOP_ID)).thenReturn(Optional.empty());

		CustomException exception = assertThrows(CustomException.class, () -> service.getSummary(SHOP_ID));

		assertEquals(ShopErrorCode.NOT_FOUND, exception.getErrorCode());
		verifyNoInteractions(shopReviewRepository);
	}

	// 샵 ID가 1보다 작으면 조회하지 않고 400을 내는지 확인합니다.
	@Test
	void rejectsInvalidShopId() {
		CustomException exception = assertThrows(CustomException.class, () -> service.getSummary(0L));

		assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
		verifyNoInteractions(shopRepository, shopReviewRepository);
	}

	private void givenPublicShop() {
		when(shopRepository.findPublicShop(SHOP_ID)).thenReturn(Optional.of(mock(Shop.class)));
	}

	private static ShopReviewRepository.RatingCount row(float rating, long reviewCount) {
		return new ShopReviewRepository.RatingCount() {
			@Override
			public Float getRating() {
				return rating;
			}

			@Override
			public long getReviewCount() {
				return reviewCount;
			}
		};
	}
}
