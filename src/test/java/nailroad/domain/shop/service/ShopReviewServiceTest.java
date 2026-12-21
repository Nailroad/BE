package nailroad.domain.shop.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.code.ReviewErrorCode;
import nailroad.domain.shop.dto.request.ReviewCreateRequest;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.ShopReview;
import nailroad.domain.shop.repository.ShopReviewRepository;
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class ShopReviewServiceTest {

	private static final long USER_ID = 7L;
	private static final long RESERVATION_ID = 21L;
	private static final String KEY = "reviews/7/123e4567-e89b-12d3-a456-426614174000.jpg";

	private final ReservationRepository reservationRepository = mock(ReservationRepository.class);
	private final ShopReviewRepository shopReviewRepository = mock(ShopReviewRepository.class);
	private final ShopReviewService service = new ShopReviewService(reservationRepository, shopReviewRepository);

	private final User customer = mock(User.class);
	private final Shop shop = mock(Shop.class);
	private final Reservation reservation = mock(Reservation.class);

	@BeforeEach
	void setUp() {
		when(customer.getId()).thenReturn(USER_ID);
		EstimateResponse response = mock(EstimateResponse.class);
		when(response.getShop()).thenReturn(shop);
		EstimateSchedule schedule = mock(EstimateSchedule.class);
		when(schedule.getEstimateResponse()).thenReturn(response);
		when(reservation.getUser()).thenReturn(customer);
		when(reservation.getEstimateSchedule()).thenReturn(schedule);
		when(reservation.getStatus()).thenReturn(ReservationStatus.COMPLETED);
		when(reservationRepository.findByIdForUpdate(RESERVATION_ID)).thenReturn(Optional.of(reservation));
		when(shopReviewRepository.save(any(ShopReview.class))).thenAnswer(invocation -> {
			ShopReview review = invocation.getArgument(0);
			ReflectionTestUtils.setField(review, "id", 41L);
			return review;
		});
	}

	// 시술 완료 예약이면 샵·작성자·예약과 함께 별점, 앞뒤 공백을 뺀 후기, 사진 순서를 저장하는지 확인합니다.
	@Test
	void createsReviewForCompletedReservation() {
		String second = "reviews/7/223e4567-e89b-12d3-a456-426614174000.webp";

		Long reviewId = service.create(USER_ID, RESERVATION_ID,
			new ReviewCreateRequest(4, "  예뻐요  ", List.of(second, KEY))).reviewId();

		assertEquals(41L, reviewId);
		ArgumentCaptor<ShopReview> captor = ArgumentCaptor.forClass(ShopReview.class);
		verify(shopReviewRepository).save(captor.capture());
		ShopReview saved = captor.getValue();
		assertEquals(shop, saved.getShop());
		assertEquals(customer, saved.getUser());
		assertEquals(reservation, saved.getReservation());
		assertEquals(4f, saved.getRating());
		assertEquals("예뻐요", saved.getContent());
		assertEquals(List.of(second, KEY), saved.getReviewImages());
	}

	// 사진 없이도 쓸 수 있는지 확인합니다.
	@Test
	void createsReviewWithoutImages() {
		service.create(USER_ID, RESERVATION_ID, new ReviewCreateRequest(5, "좋아요", null));

		ArgumentCaptor<ShopReview> captor = ArgumentCaptor.forClass(ShopReview.class);
		verify(shopReviewRepository).save(captor.capture());
		assertEquals(List.of(), captor.getValue().getReviewImages());
	}

	// 다른 사람의 예약이거나 없는 예약이면 찾을 수 없다는 오류를 내는지 확인합니다.
	@Test
	void rejectsOthersOrMissingReservation() {
		assertFails(ReviewErrorCode.RESERVATION_NOT_FOUND, 99L, RESERVATION_ID, List.of());

		when(reservationRepository.findByIdForUpdate(77L)).thenReturn(Optional.empty());
		assertFails(ReviewErrorCode.RESERVATION_NOT_FOUND, USER_ID, 77L, List.of());
	}

	// 시술이 끝나지 않은 예약이면 쓸 수 없는지 확인합니다.
	@Test
	void rejectsReservationNotCompleted() {
		when(reservation.getStatus()).thenReturn(ReservationStatus.CONFIRMED);

		assertFails(ReviewErrorCode.NOT_COMPLETED, USER_ID, RESERVATION_ID, List.of());
	}

	// 이미 리뷰를 쓴 예약이면 쓸 수 없는지 확인합니다.
	@Test
	void rejectsSecondReview() {
		when(shopReviewRepository.existsByReservation_Id(RESERVATION_ID)).thenReturn(true);

		assertFails(ReviewErrorCode.ALREADY_WRITTEN, USER_ID, RESERVATION_ID, List.of());
	}

	// 내 경로로 발급된 리뷰 사진 키가 아니면 예약을 조회하기 전에 거절하는지 확인합니다.
	@ParameterizedTest
	@ValueSource(strings = {
		"reviews/8/123e4567-e89b-12d3-a456-426614174000.jpg",
		"estimates/7/123e4567-e89b-12d3-a456-426614174000.jpg",
		"reviews/7/../8/123e4567-e89b-12d3-a456-426614174000.jpg",
		"reviews/7/photo.jpg",
		"reviews/7/123e4567-e89b-12d3-a456-426614174000.gif"
	})
	void rejectsKeysOutsideTheWritersPath(String imageKey) {
		assertFails(ReviewErrorCode.INVALID_IMAGE_KEY, USER_ID, RESERVATION_ID, List.of(imageKey));
		verifyNoInteractions(reservationRepository);
	}

	// 같은 사진 키를 두 번 보내면 거절하는지 확인합니다.
	@Test
	void rejectsDuplicateImageKeys() {
		assertFails(ReviewErrorCode.DUPLICATE_IMAGE_KEY, USER_ID, RESERVATION_ID, List.of(KEY, KEY));
	}

	private void assertFails(ReviewErrorCode expected, long userId, long reservationId, List<String> imageKeys) {
		CustomException exception = assertThrows(CustomException.class, () -> service.create(userId, reservationId,
			new ReviewCreateRequest(5, "좋아요", imageKeys)));

		assertEquals(expected, exception.getErrorCode());
		verify(shopReviewRepository, never()).save(any());
	}
}
