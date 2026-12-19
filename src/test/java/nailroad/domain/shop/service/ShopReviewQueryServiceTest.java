package nailroad.domain.shop.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.dto.response.ReviewListResponse;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse.RatingCount;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.ShopReview;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.shop.repository.ShopReviewRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.SliceImpl;
import org.springframework.test.util.ReflectionTestUtils;

class ShopReviewQueryServiceTest {

	private static final long SHOP_ID = 3L;

	private final ShopRepository shopRepository = mock(ShopRepository.class);
	private final ShopReviewRepository shopReviewRepository = mock(ShopReviewRepository.class);
	private final ShopReviewQueryService service = new ShopReviewQueryService(shopRepository, shopReviewRepository,
		new CloudFrontImageUrlService("https://images.example.com"));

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

	// 리뷰를 목록 항목으로 바꿀 때 익명 닉네임, 정수 별점, 사진 URL을 담는지 확인합니다.
	@Test
	void listsReviewsWithAnonymousNicknameAndImageUrls() {
		givenPublicShop();
		ShopReview review = review(120L, 13L, 5f, List.of("reviews/13/a.jpg", "reviews/13/b.png"));
		when(shopReviewRepository.findPage(eq(SHOP_ID), eq(Long.MAX_VALUE), any(Pageable.class)))
			.thenReturn(new SliceImpl<>(List.of(review), PageRequest.ofSize(20), false));

		ReviewListResponse response = service.getList(SHOP_ID, null, null);

		ReviewListResponse.Item item = response.items().getFirst();
		assertEquals(120L, item.reviewId());
		assertEquals("익명의 호랑이", item.nickname());
		assertEquals(5, item.rating());
		assertEquals("좋아요", item.content());
		assertEquals(List.of("https://images.example.com/reviews/13/a.jpg",
			"https://images.example.com/reviews/13/b.png"), item.imageUrls());
		assertEquals(20, response.size());
		assertFalse(response.hasNext());
		assertNull(response.nextCursor());
	}

	// 다음 페이지가 있으면 이번 페이지 마지막 리뷰 ID를 nextCursor로 주고, 받은 cursor로 다음 페이지를 조회하는지 확인합니다.
	@Test
	void returnsLastReviewIdAsNextCursor() {
		givenPublicShop();
		List<ShopReview> reviews = List.of(review(90L, 1L, 4f, List.of()), review(85L, 2L, 3f, List.of()));
		when(shopReviewRepository.findPage(eq(SHOP_ID), eq(100L), any(Pageable.class)))
			.thenReturn(new SliceImpl<>(reviews, PageRequest.ofSize(2), true));

		ReviewListResponse response = service.getList(SHOP_ID, 100L, 2);

		assertTrue(response.hasNext());
		assertEquals(85L, response.nextCursor());
		assertEquals(List.of(), response.items().getLast().imageUrls());
		verify(shopReviewRepository).findPage(SHOP_ID, 100L, PageRequest.ofSize(2));
	}

	// 리뷰가 없으면 빈 목록과 다음 페이지 없음을 내려주는지 확인합니다.
	@Test
	void returnsEmptyListWhenNoReview() {
		givenPublicShop();
		when(shopReviewRepository.findPage(eq(SHOP_ID), anyLong(), any(Pageable.class)))
			.thenReturn(new SliceImpl<>(List.of(), PageRequest.ofSize(20), false));

		ReviewListResponse response = service.getList(SHOP_ID, null, null);

		assertEquals(List.of(), response.items());
		assertFalse(response.hasNext());
		assertNull(response.nextCursor());
	}

	// 페이지 크기가 1~100을 벗어나거나 cursor가 1보다 작으면 조회하지 않고 400을 내는지 확인합니다.
	@ParameterizedTest
	@CsvSource(value = {"null, 0", "null, 101", "0, 20", "-1, 20"}, nullValues = "null")
	void rejectsInvalidPageRequest(Long cursor, Integer size) {
		CustomException exception = assertThrows(CustomException.class, () -> service.getList(SHOP_ID, cursor, size));

		assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
		verifyNoInteractions(shopRepository, shopReviewRepository);
	}

	// 공개되지 않았거나 없는 샵의 리뷰 목록은 조회하지 않고 404를 내는지 확인합니다.
	@Test
	void rejectsListOfShopNotPublic() {
		when(shopRepository.findPublicShop(SHOP_ID)).thenReturn(Optional.empty());

		CustomException exception = assertThrows(CustomException.class, () -> service.getList(SHOP_ID, null, null));

		assertEquals(ShopErrorCode.NOT_FOUND, exception.getErrorCode());
		verifyNoInteractions(shopReviewRepository);
	}

	// 같은 회원은 항상 같은 익명 닉네임이고, 동물 목록을 한 바퀴 돌면 처음 동물로 돌아오는지 확인합니다.
	@Test
	void keepsSameNicknameForSameUser() {
		assertEquals("익명의 사자", ShopReviewQueryService.anonymousNickname(12L));
		assertEquals(ShopReviewQueryService.anonymousNickname(7L), ShopReviewQueryService.anonymousNickname(7L));
		assertEquals(ShopReviewQueryService.anonymousNickname(0L), ShopReviewQueryService.anonymousNickname(24L));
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

	private static ShopReview review(long reviewId, long userId, float rating, List<String> imageKeys) {
		User user = mock(User.class);
		when(user.getId()).thenReturn(userId);
		ShopReview review = ShopReview.builder().shop(mock(Shop.class)).user(user).rating(rating).content("좋아요")
			.reviewImages(imageKeys).build();
		ReflectionTestUtils.setField(review, "id", reviewId);
		return review;
	}
}
