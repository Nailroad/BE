package nailroad.domain.shop.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.code.ReviewErrorCode;
import nailroad.domain.shop.dto.request.ReviewCreateRequest;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.ShopReview;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopReviewRepository;
import nailroad.domain.shop.repository.ShopReviewRepository.RatingCount;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

/** 리뷰 작성을 실제 PostgreSQL에서 확인한다: 사진 배열 저장, 예약당 하나 제약. */
@SpringJUnitConfig(ShopReviewPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class ShopReviewPersistenceTest {

	private static final LocalDateTime STARTS_AT = LocalDateTime.of(2026, 12, 12, 12, 0);
	private static final String IMAGE_1 = "reviews/%d/123e4567-e89b-12d3-a456-426614174000.jpg";
	private static final String IMAGE_2 = "reviews/%d/223e4567-e89b-12d3-a456-426614174000.png";

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "shop_review_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private ShopReviewService service;
	@Autowired
	private ShopReviewRepository shopReviewRepository;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private User customer;
	private Shop shop;
	private Designer designer;

	@BeforeEach
	void setUp() {
		customer = user("customer", AccountType.CUSTOMER);
		shop = persist(Shop.builder().user(user("owner", AccountType.SHOP_OWNER)).shopName("손샘물")
			.shopAddress("서울특별시 서대문구 이대로 21").approvalStatus(ShopApprovalStatus.APPROVED).build());
		designer = persist(Designer.builder().shop(shop).name("수연").build());
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("ShopReview", "Reservation", "EstimateSchedule",
				"EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 시술 완료 예약에 리뷰를 쓰면 샵·예약·별점·후기·사진 순서·작성 시각이 저장되는지 확인합니다.
	@Test
	void storesReviewWithImagesInOrder() {
		Reservation reservation = reservation(ReservationStatus.COMPLETED);
		List<String> images = List.of(IMAGE_2.formatted(customer.getId()), IMAGE_1.formatted(customer.getId()));

		Long reviewId = service.create(customer.getId(), reservation.getId(),
			new ReviewCreateRequest(5, " 너무 예뻐요 ", images)).reviewId();

		transactionTemplate.executeWithoutResult(status -> {
			ShopReview review = entityManager.find(ShopReview.class, reviewId);
			assertEquals(shop.getId(), review.getShop().getId());
			assertEquals(customer.getId(), review.getUser().getId());
			assertEquals(reservation.getId(), review.getReservation().getId());
			assertEquals(5f, review.getRating());
			assertEquals("너무 예뻐요", review.getContent());
			assertEquals(images, review.getReviewImages());
			assertNotNull(review.getCreatedAt());
		});
	}

	// 같은 예약에 두 번 쓰면 이미 썼다는 오류를 내고, DB 제약도 두 번째 리뷰를 막는지 확인합니다.
	@Test
	void allowsOneReviewPerReservation() {
		Reservation reservation = reservation(ReservationStatus.COMPLETED);
		service.create(customer.getId(), reservation.getId(), new ReviewCreateRequest(4, "좋아요", null));

		CustomException exception = assertThrows(CustomException.class, () -> service.create(customer.getId(),
			reservation.getId(), new ReviewCreateRequest(5, "또 써요", null)));
		assertEquals(ReviewErrorCode.ALREADY_WRITTEN, exception.getErrorCode());

		assertThrows(PersistenceException.class, () -> transactionTemplate.executeWithoutResult(status -> {
			entityManager.persist(ShopReview.builder().shop(entityManager.find(Shop.class, shop.getId()))
				.user(entityManager.find(User.class, customer.getId()))
				.reservation(entityManager.find(Reservation.class, reservation.getId()))
				.rating(3f).content("중복").build());
			entityManager.flush();
		}));
	}

	// 시술이 끝나지 않은 예약에는 리뷰를 쓸 수 없는지 확인합니다.
	@Test
	void rejectsReservationNotCompleted() {
		Reservation reservation = reservation(ReservationStatus.CONFIRMED);

		CustomException exception = assertThrows(CustomException.class, () -> service.create(customer.getId(),
			reservation.getId(), new ReviewCreateRequest(5, "좋아요", null)));

		assertEquals(ReviewErrorCode.NOT_COMPLETED, exception.getErrorCode());
	}

	// 샵 하나의 리뷰만 별점별로 묶어 세는지 실제 DB에서 확인합니다.
	@Test
	void countsReviewsByRatingOfOneShop() {
		Shop otherShop = persist(Shop.builder().user(user("other-owner", AccountType.SHOP_OWNER)).shopName("다른 샵")
			.shopAddress("서울특별시 마포구 양화로 45").approvalStatus(ShopApprovalStatus.APPROVED).build());
		persistReview(shop, 5f);
		persistReview(shop, 5f);
		persistReview(shop, 3f);
		persistReview(otherShop, 1f);

		Map<Float, Long> counts = shopReviewRepository.countByRating(shop.getId()).stream()
			.collect(Collectors.toMap(RatingCount::getRating, RatingCount::getReviewCount));

		assertEquals(Map.of(5f, 2L, 3f, 1L), counts);
	}

	// 샵 하나의 리뷰만 최신순으로 가져오고, cursor 경계와 다음 페이지 여부가 맞는지 실제 DB에서 확인합니다.
	@Test
	void pagesReviewsOfOneShopNewestFirst() {
		Shop otherShop = persist(Shop.builder().user(user("other-owner", AccountType.SHOP_OWNER)).shopName("다른 샵")
			.shopAddress("서울특별시 마포구 양화로 45").approvalStatus(ShopApprovalStatus.APPROVED).build());
		Long first = persistReview(shop, 5f).getId();
		persistReview(otherShop, 1f);
		Long second = persistReview(shop, 4f).getId();
		Long third = persistReview(shop, 3f).getId();

		Slice<ShopReview> firstPage = shopReviewRepository.findPage(shop.getId(), Long.MAX_VALUE, PageRequest.ofSize(2));
		Slice<ShopReview> lastPage = shopReviewRepository.findPage(shop.getId(), second, PageRequest.ofSize(2));

		assertEquals(List.of(third, second), firstPage.stream().map(ShopReview::getId).toList());
		assertTrue(firstPage.hasNext());
		assertEquals(List.of(first), lastPage.stream().map(ShopReview::getId).toList());
		assertFalse(lastPage.hasNext());
	}

	private ShopReview persistReview(Shop reviewedShop, float rating) {
		return persist(ShopReview.builder().shop(reviewedShop).user(customer).rating(rating).content("좋아요").build());
	}

	private Reservation reservation(ReservationStatus status) {
		Estimate estimate = persist(Estimate.builder().user(customer).estimateImageUrl("estimates/nail.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(STARTS_AT)
			.removalType(RemovalType.NONE).build());
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate).shop(shop)
			.status(EstimateResponseStatus.PROPOSED).expiresAt(STARTS_AT).build());
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response).designer(designer)
			.startsAt(STARTS_AT).endsAt(STARTS_AT.plusHours(3)).build());
		return persist(Reservation.builder().user(customer).estimateSchedule(schedule).status(status)
			.startsAt(STARTS_AT).endsAt(STARTS_AT.plusMinutes(90)).build());
	}

	private User user(String prefix, AccountType accountType) {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId(prefix + "-" + UUID.randomUUID())
			.name(prefix).accountType(accountType).build());
	}

	private <T> T persist(T entity) {
		return Objects.requireNonNull(transactionTemplate.execute(status -> {
			entityManager.persist(entity);
			return entity;
		}));
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {Reservation.class, Estimate.class, Shop.class, User.class, Design.class})
	@EnableJpaRepositories(basePackageClasses = {ReservationRepository.class, ShopReviewRepository.class})
	@Import({ShopReviewService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
