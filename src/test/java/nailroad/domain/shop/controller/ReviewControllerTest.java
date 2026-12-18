package nailroad.domain.shop.controller;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import nailroad.domain.shop.dto.request.ReviewCreateRequest;
import nailroad.domain.shop.dto.response.ReviewCreateResponse;
import nailroad.domain.shop.service.ShopReviewService;
import nailroad.domain.user.entity.User;
import nailroad.global.response.ApiResponse;
import org.junit.jupiter.api.Test;

class ReviewControllerTest {

	private final ShopReviewService service = mock(ShopReviewService.class);
	private final ReviewController controller = new ReviewController(service);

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
}
