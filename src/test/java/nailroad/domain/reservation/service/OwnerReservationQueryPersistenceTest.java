package nailroad.domain.reservation.service;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.ListResponse;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringJUnitConfig(OwnerReservationQueryPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class OwnerReservationQueryPersistenceTest {

	private static final String CDN = "https://cdn.nailroad.test";
	/** 사장님이 제안한 일정: 12월 12일 12:00~15:00, 시술 90분, 가격 68,000원 */
	private static final LocalDateTime SCHEDULE_STARTS_AT = LocalDateTime.of(2026, 12, 12, 12, 0);
	private static final LocalDateTime SCHEDULE_ENDS_AT = LocalDateTime.of(2026, 12, 12, 15, 0);
	private static final int DURATION_MINUTES = 90;
	private static final int PRICE = 68_000;
	/** 상태가 마지막으로 바뀐 시각의 기준 */
	private static final LocalDateTime CHANGED_AT = LocalDateTime.of(2026, 12, 10, 10, 0);

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "owner_reservation_query_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private OwnerReservationService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private User owner;
	private Shop shop;
	private Designer designer;

	@BeforeEach
	void setUp() {
		owner = user("owner", "사장님", AccountType.SHOP_OWNER);
		shop = shop(owner);
		designer = persist(Designer.builder().shop(shop).name("수연").build());
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Reservation", "EstimateSchedule",
				"EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 내 샵의 예약만, 상태가 최근에 바뀐 순서로 목록 항목의 값과 함께 조회되는지 확인한다.
	@Test
	void listsOwnShopReservationsByRecentChange() {
		Reservation older = reservation(customer("김민지"), ReservationStatus.REQUESTED, CHANGED_AT.minusHours(2));
		Reservation newest = reservation(customer("이서연"), ReservationStatus.DEPOSIT_PENDING, CHANGED_AT);
		Reservation middle = reservation(customer("박지우"), ReservationStatus.CONFIRMED, CHANGED_AT.minusHours(1));
		reservationOfOtherShop(CHANGED_AT.plusHours(1));

		ListResponse list = service.getList(owner.getId(), null, null);

		assertEquals(List.of(newest.getId(), middle.getId(), older.getId()), ids(list));
		ListResponse.Item first = list.items().getFirst();
		assertEquals(ReservationStatus.DEPOSIT_PENDING, first.status());
		assertEquals("이서연", first.customerName());
		assertEquals(CDN + "/estimates/nail.jpg", first.imageUrl());
		assertEquals(SCHEDULE_STARTS_AT, first.startsAt());
		assertEquals(CHANGED_AT, first.updatedAt());
		assertFalse(list.hasNext());
		assertNull(list.nextCursor());
	}

	// 거절·취소된 예약과 시술이 끝난 예약까지 모든 상태가 목록에 나오는지 확인한다.
	@ParameterizedTest
	@EnumSource(ReservationStatus.class)
	void listsEveryStatus(ReservationStatus status) {
		Reservation reservation = reservation(customer("김민지"), status, CHANGED_AT);

		assertEquals(List.of(reservation.getId()), ids(service.getList(owner.getId(), null, null)));
	}

	// 샵이 없거나 예약이 없는 사장님은 빈 목록을 받는지 확인한다.
	@Test
	void returnsEmptyListWithoutReservations() {
		reservationOfOtherShop(CHANGED_AT);

		ListResponse list = service.getList(user("new-owner", "새 사장님", AccountType.SHOP_OWNER).getId(), null, null);

		assertTrue(list.items().isEmpty());
		assertFalse(list.hasNext());
	}

	// 커서를 넘겨 다음 페이지를 이어 받으면, 상태 변경 시각이 같은 예약도 빠지거나 겹치지 않는지 확인한다.
	@Test
	void pagesWithCursorWithoutGapsOrDuplicates() {
		User customer = customer("김민지");
		List<Long> expected = new ArrayList<>();
		// 같은 시각에 바뀐 예약 3건을 페이지 경계에 걸치게 둔다.
		expected.add(reservation(customer, ReservationStatus.REQUESTED, CHANGED_AT).getId());
		expected.add(reservation(customer, ReservationStatus.REQUESTED, CHANGED_AT.minusMinutes(10)).getId());
		expected.add(reservation(customer, ReservationStatus.REQUESTED, CHANGED_AT.minusMinutes(10)).getId());
		expected.add(reservation(customer, ReservationStatus.REQUESTED, CHANGED_AT.minusMinutes(10)).getId());
		expected.add(reservation(customer, ReservationStatus.REQUESTED, CHANGED_AT.minusMinutes(20)).getId());
		// 같은 시각이면 나중에 만든 예약이 먼저 나온다.
		List<Long> sameTime = new ArrayList<>(expected.subList(1, 4));
		sameTime.sort((left, right) -> Long.compare(right, left));
		expected.subList(1, 4).clear();
		expected.addAll(1, sameTime);

		List<Long> collected = new ArrayList<>();
		String cursor = null;
		int pages = 0;
		do {
			ListResponse page = service.getList(owner.getId(), cursor, 2);
			collected.addAll(ids(page));
			assertEquals(page.hasNext(), page.nextCursor() != null);
			cursor = page.nextCursor();
			pages++;
		} while (cursor != null);

		assertEquals(expected, collected);
		assertEquals(3, pages);
	}

	// 페이지 크기가 범위를 벗어나거나 커서를 읽을 수 없으면 잘못된 요청으로 거절하는지 확인한다.
	@ParameterizedTest
	@ValueSource(ints = {0, 101})
	void rejectsOutOfRangeSize(int size) {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getList(owner.getId(), null, size));

		assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
	}

	@ParameterizedTest
	@ValueSource(strings = {"not-a-cursor", "", "MjAyNi0xMi0xMFQxMDowMA"})
	void rejectsMalformedCursor(String cursor) {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getList(owner.getId(), cursor, null));

		assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
	}

	// 상세에서 고객 이름, 시술 정보, 예약 시각, 디자이너, 가격, 소요 시간, 참고사항을 모두 받는지 확인한다.
	@Test
	void returnsDetailOfOwnShopReservation() {
		Reservation reservation = reservation(customer("김민지"), ReservationStatus.REQUESTED, CHANGED_AT);

		DetailResponse detail = service.getDetail(owner.getId(), reservation.getId());

		assertEquals(reservation.getId(), detail.reservationId());
		assertEquals(ReservationStatus.REQUESTED, detail.status());
		assertEquals("김민지", detail.customerName());
		assertEquals(CDN + "/estimates/nail.jpg", detail.imageUrl());
		assertEquals(false, detail.extensionRequired());
		assertEquals(RemovalType.DIFFERENT_SALON, detail.removalType());
		assertEquals(SCHEDULE_STARTS_AT, detail.startsAt());
		assertEquals("수연", detail.designerName());
		assertEquals(PRICE, detail.price());
		assertEquals(DURATION_MINUTES, detail.durationMinutes());
		assertEquals("투명한 핑크 시럽네일로 부탁드려요.", detail.customerRequest());
	}

	// 다른 샵의 예약이나 없는 예약은 찾을 수 없다고 응답하는지 확인한다.
	@Test
	void hidesReservationOfOtherShop() {
		Reservation others = reservationOfOtherShop(CHANGED_AT);

		CustomException exception = assertThrows(CustomException.class,
			() -> service.getDetail(owner.getId(), others.getId()));

		assertEquals(ReservationErrorCode.RESERVATION_NOT_FOUND, exception.getErrorCode());
	}

	@Test
	void rejectsUnknownReservation() {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getDetail(owner.getId(), Long.MAX_VALUE));

		assertEquals(ReservationErrorCode.RESERVATION_NOT_FOUND, exception.getErrorCode());
	}

	private List<Long> ids(ListResponse list) {
		return list.items().stream().map(ListResponse.Item::reservationId).toList();
	}

	private User customer(String name) {
		return user("customer-" + UUID.randomUUID(), name, AccountType.CUSTOMER);
	}

	private User user(String providerId, String name, AccountType accountType) {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId(providerId).name(name)
			.accountType(accountType).build());
	}

	private Shop shop(User shopOwner) {
		return persist(Shop.builder().user(shopOwner).shopName("손샘물").shopAddress("서울특별시 서대문구 이대로 21")
			.approvalStatus(ShopApprovalStatus.APPROVED).build());
	}

	private Reservation reservationOfOtherShop(LocalDateTime changedAt) {
		Shop otherShop = shop(user("other-owner-" + UUID.randomUUID(), "다른 사장님", AccountType.SHOP_OWNER));
		Designer otherDesigner = persist(Designer.builder().shop(otherShop).name("다른 디자이너").build());
		return reservation(customer("최하늘"), otherShop, otherDesigner, ReservationStatus.REQUESTED, changedAt);
	}

	private Reservation reservation(User customer, ReservationStatus status, LocalDateTime changedAt) {
		return reservation(customer, shop, designer, status, changedAt);
	}

	/** 견적 응답 작성 API가 아직 없어 가격과 소요 시간은 쿼리로 넣고, 상태 변경 시각도 쿼리로 정한다. */
	private Reservation reservation(User customer, Shop reservedShop, Designer reservedDesigner,
		ReservationStatus status, LocalDateTime changedAt) {
		Estimate estimate = persist(Estimate.builder().user(customer).estimateImageUrl("estimates/nail.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(changedAt.plusHours(24))
			.extensionRequired(false).removalType(RemovalType.DIFFERENT_SALON)
			.customerRequest("투명한 핑크 시럽네일로 부탁드려요.").build());
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate).shop(reservedShop)
			.status(EstimateResponseStatus.PENDING).build());
		transactionTemplate.executeWithoutResult(tx -> entityManager.createQuery("""
				update EstimateResponse r
				set r.status = :status, r.price = :price, r.durationTimes = :duration
				where r.id = :id
				""").setParameter("status", EstimateResponseStatus.PROPOSED).setParameter("price", PRICE)
			.setParameter("duration", DURATION_MINUTES).setParameter("id", response.getId()).executeUpdate());
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response)
			.designer(reservedDesigner).startsAt(SCHEDULE_STARTS_AT).endsAt(SCHEDULE_ENDS_AT).build());
		Reservation reservation = persist(Reservation.builder().user(customer).estimateSchedule(schedule)
			.status(status).startsAt(SCHEDULE_STARTS_AT)
			.endsAt(SCHEDULE_STARTS_AT.plusMinutes(DURATION_MINUTES)).build());
		transactionTemplate.executeWithoutResult(tx -> entityManager
			.createQuery("update Reservation r set r.updatedAt = :changedAt where r.id = :id")
			.setParameter("changedAt", changedAt).setParameter("id", reservation.getId()).executeUpdate());
		return reservation;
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
	@EnableJpaRepositories(basePackageClasses = ReservationRepository.class)
	@Import({OwnerReservationService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		CloudFrontImageUrlService cloudFrontImageUrlService() {
			return new CloudFrontImageUrlService(CDN);
		}
	}
}
