package nailroad.domain.shop.controller;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import nailroad.domain.shop.dto.request.ReviewCreateRequest;
import nailroad.domain.shop.dto.response.ReviewCreateResponse;
import nailroad.domain.shop.dto.response.ReviewListResponse;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse;
import nailroad.domain.shop.service.ShopReviewQueryService;
import nailroad.domain.shop.service.ShopReviewService;
import nailroad.domain.user.entity.User;
import nailroad.global.response.ApiResponse;
import org.junit.jupiter.api.Test;

class ReviewControllerTest {

	private final ShopReviewService service = mock(ShopReviewService.class);
	private final ShopReviewQueryService queryService = mock(ShopReviewQueryService.class);
	private final ReviewController controller = new ReviewController(service, queryService);

	// 인증된 사용자 ID와 경로의 예약 ID, 요청 본문으로 리뷰를 쓰는지 확인합니다.
	@Test
	void createsReviewForAuthenticatedUser() {
		User user = mock(User.class);
		when(user.getId()).thenReturn(7L);
		ReviewCreateRequest request = new ReviewCreateRequest(5, "좋아요", List.of());
		ReviewCreateResponse created = new ReviewCreateResponse(41L);
		when(service.create(7L, 21L, request)).thenReturn(created);

		ApiResponse<ReviewCreateResponse> response = controller.create(user, 21L, request);

		assertSame(created, response.getResult());
	}

	// 경로의 샵 ID로 리뷰 요약을 조회해 그대로 돌려주는지 확인합니다.
	@Test
	void returnsReviewSummaryOfShop() {
		ReviewSummaryResponse summary = new ReviewSummaryResponse(1, 5.0,
			List.of(new ReviewSummaryResponse.RatingCount(5, 1)));
		when(queryService.getSummary(3L)).thenReturn(summary);

		ApiResponse<ReviewSummaryResponse> response = controller.getSummary(3L);

		assertSame(summary, response.getResult());
	}

	// 경로의 샵 ID와 cursor, size로 리뷰 목록을 조회해 그대로 돌려주는지 확인합니다.
	@Test
	void returnsReviewListOfShop() {
		ReviewListResponse list = new ReviewListResponse(List.of(), 10, false, null);
		when(queryService.getList(3L, 50L, 10)).thenReturn(list);

		ApiResponse<ReviewListResponse> response = controller.getList(3L, 50L, 10);

		assertSame(list, response.getResult());
	}
}
