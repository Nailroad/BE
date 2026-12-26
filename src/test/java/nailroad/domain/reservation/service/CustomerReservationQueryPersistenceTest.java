package nailroad.domain.reservation.service;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.CurrentResponse;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.Deposit;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.PastListResponse;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.ShopReview;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopReviewRepository;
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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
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

@SpringJUnitConfig(CustomerReservationQueryPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.reservation.deposit-account.bank-name=국민은행",
	"app.reservation.deposit-account.account-number=123-456-789012",
	"app.reservation.deposit-account.account-holder=네일로드"
})
class CustomerReservationQueryPersistenceTest {

	private static final String CDN = "https://cdn.nailroad.test";
	/** 지금: 12월 12일 14:00 */
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 14, 0);
	/** 아직 시술 전인 예약의 시작 시각 */
	private static final LocalDateTime UPCOMING = NOW.plusDays(1);
	/** 시술이 이미 끝난 예약의 시작 시각 */
	private static final LocalDateTime ENDED = NOW.minusDays(1);
	private static final int DURATION_MINUTES = 90;
	private static final int PRICE = 68_000;
	private static final LocalDateTime DEPOSIT_DUE_AT = NOW.plusHours(6);
	private static final Deposit DEPOSIT = new Deposit(20_000, DEPOSIT_DUE_AT, "국민은행", "123-456-789012", "네일로드");
	/** 진행 중인 예약으로 나오는 상태. 나머지(거절·취소·시술 완료)는 지난 예약으로 나온다. */
	private static final Set<ReservationStatus> ACTIVE = Set.of(ReservationStatus.REQUESTED,
		ReservationStatus.DEPOSIT_PENDING, ReservationStatus.DEPOSIT_CONFIRMED, ReservationStatus.CHANGE_REQUESTED,
		ReservationStatus.CONFIRMED, ReservationStatus.CHANGED);

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "customer_reservation_query_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private CustomerReservationService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private User customer;
	private Shop shop;
	private Designer designer;

	@BeforeEach
	void setUp() {
		customer = user("김민지", AccountType.CUSTOMER);
		shop = persist(Shop.builder().user(user("사장님", AccountType.SHOP_OWNER)).shopName("손샘물")
			.shopAddress("서울특별시 서대문구 이대로 21").approvalStatus(ShopApprovalStatus.APPROVED).build());
		designer = persist(Designer.builder().shop(shop).name("수연").build());
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("ShopReview", "ReservationPayment", "Reservation",
				"EstimateSchedule", "EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 진행 중인 예약을 카드에 필요한 값과 함께 받는지 확인한다. 입금 대기가 아니면 예약금 정보는 없다.
	@Test
	void returnsCurrentReservation() {
		Reservation reservation = reservation(customer, ReservationStatus.REQUESTED, UPCOMING);
		reservation(user("박지우", AccountType.CUSTOMER), ReservationStatus.REQUESTED, UPCOMING);

		CurrentResponse current = service.getCurrent(customer.getId());

		assertEquals(reservation.getId(), current.reservationId());
		assertEquals(ReservationStatus.REQUESTED, current.status());
		assertEquals("손샘물", current.shopName());
		assertEquals(CDN + "/estimates/nail.jpg", current.imageUrl());
		assertEquals(UPCOMING, current.startsAt());
		assertEquals(DURATION_MINUTES, current.durationMinutes());
		assertNull(current.deposit());
	}

	// 진행 중인 예약이 없으면 null을 받는지 확인한다. 다른 고객의 예약은 보이지 않는다.
	@Test
	void returnsNullWithoutCurrentReservation() {
		reservation(user("박지우", AccountType.CUSTOMER), ReservationStatus.REQUESTED, UPCOMING);

		assertNull(service.getCurrent(customer.getId()));
	}

	// 입금 대기 예약이면 진행 중 예약과 상세에서 예약금, 입금 기한, 입금 계좌를 함께 받는지 확인한다.
	@Test
	void includesDepositWhilePending() {
		Reservation reservation = reservation(customer, ReservationStatus.DEPOSIT_PENDING, UPCOMING);
		payment(reservation);

		assertEquals(DEPOSIT, service.getCurrent(customer.getId()).deposit());
		assertEquals(DEPOSIT, service.getDetail(customer.getId(), reservation.getId()).deposit());
	}

	// 관리자가 입금을 확인한 뒤에는 예약금 정보가 남아 있어도 계좌를 보여주지 않는지 확인한다.
	@Test
	void hidesDepositAfterConfirmed() {
		Reservation reservation = reservation(customer, ReservationStatus.DEPOSIT_CONFIRMED, UPCOMING);
		payment(reservation);

		assertNull(service.getCurrent(customer.getId()).deposit());
		assertNull(service.getDetail(customer.getId(), reservation.getId()).deposit());
	}

	// 모든 예약은 상태에 따라 진행 중 예약과 지난 예약 중 한 곳에만 나오는지 확인한다.
	// 시술 시각은 보지 않는다. 시술이 끝난 확정 예약은 자동 처리로 COMPLETED가 된 뒤 지난 예약으로 간다.
	@ParameterizedTest
	@MethodSource("everyStatusBeforeAndAfterVisit")
	void placesEveryReservationInCurrentOrPast(ReservationStatus status, LocalDateTime startsAt) {
		Reservation reservation = reservation(customer, status, startsAt);

		CurrentResponse current = service.getCurrent(customer.getId());
		PastListResponse past = service.getPast(customer.getId(), null, null);

		if (ACTIVE.contains(status)) {
			assertEquals(reservation.getId(), current.reservationId());
			assertEquals(status, current.status());
			assertTrue(past.items().isEmpty());
		} else {
			assertNull(current);
			assertEquals(List.of(reservation.getId()), ids(past));
			assertEquals(status, past.items().getFirst().status());
		}
	}

	static Stream<Arguments> everyStatusBeforeAndAfterVisit() {
		return Arrays.stream(ReservationStatus.values())
			.flatMap(status -> Stream.of(Arguments.of(status, UPCOMING), Arguments.of(status, ENDED)));
	}

	// 지난 예약을 최근에 신청한 순서로, 목록 항목의 값과 함께 받는지 확인한다.
	@Test
	void listsPastReservationsNewestFirst() {
		Reservation first = reservation(customer, ReservationStatus.COMPLETED, ENDED);
		Reservation second = reservation(customer, ReservationStatus.CANCELLED, UPCOMING);
		Reservation third = reservation(customer, ReservationStatus.REJECTED, ENDED);
		reservation(user("박지우", AccountType.CUSTOMER), ReservationStatus.CANCELLED, ENDED);

		PastListResponse past = service.getPast(customer.getId(), null, null);

		assertEquals(List.of(third.getId(), second.getId(), first.getId()), ids(past));
		PastListResponse.Item completed = past.items().getLast();
		assertEquals(ReservationStatus.COMPLETED, completed.status());
		assertEquals("손샘물", completed.shopName());
		assertEquals("서울특별시 서대문구 이대로 21", completed.shopAddress());
		assertEquals(CDN + "/estimates/nail.jpg", completed.imageUrl());
		assertEquals(ENDED, completed.startsAt());
		assertEquals(PRICE, completed.price());
		assertFalse(past.hasNext());
		assertNull(past.nextCursor());
	}

	// 지난 예약마다 리뷰를 썼는지 알려주는지 확인한다.
	@Test
	void marksReviewedReservations() {
		Reservation reviewed = reservation(customer, ReservationStatus.COMPLETED, ENDED);
		reservation(customer, ReservationStatus.COMPLETED, ENDED);
		persist(ShopReview.builder().shop(shop).user(customer).reservation(reviewed).rating(5f).build());

		assertEquals(List.of(false, true), service.getPast(customer.getId(), null, null).items().stream()
			.map(PastListResponse.Item::isReviewed).toList());
	}

	// 커서(마지막 예약 ID)를 넘겨 다음 페이지를 이어 받으면, 예약이 빠지거나 겹치지 않는지 확인한다.
	@Test
	void pagesWithCursorWithoutGapsOrDuplicates() {
		List<Long> expected = new ArrayList<>();
		for (int index = 0; index < 5; index++) {
			expected.addFirst(reservation(customer, ReservationStatus.CANCELLED, ENDED).getId());
		}

		List<Long> collected = new ArrayList<>();
		Long cursor = null;
		int pages = 0;
		do {
			PastListResponse page = service.getPast(customer.getId(), cursor, 2);
			collected.addAll(ids(page));
			assertEquals(page.hasNext(), page.nextCursor() != null);
			cursor = page.nextCursor();
			pages++;
		} while (cursor != null);

		assertEquals(expected, collected);
		assertEquals(3, pages);
	}

	// 페이지 크기가 범위를 벗어나거나 커서가 1보다 작으면 잘못된 요청으로 거절하는지 확인한다.
	@ParameterizedTest
	@ValueSource(ints = {0, 101})
	void rejectsOutOfRangeSize(int size) {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getPast(customer.getId(), null, size));

		assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
	}

	@ParameterizedTest
	@ValueSource(longs = {0, -1})
	void rejectsInvalidCursor(long cursor) {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getPast(customer.getId(), cursor, null));

		assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
	}

	// 상세에서 시술 정보, 샵 이름, 예약 시각, 소요 시간, 상태를 모두 받는지 확인한다.
	@Test
	void returnsDetailOfOwnReservation() {
		Reservation reservation = reservation(customer, ReservationStatus.COMPLETED, ENDED);

		DetailResponse detail = service.getDetail(customer.getId(), reservation.getId());

		assertEquals(reservation.getId(), detail.reservationId());
		assertEquals(ReservationStatus.COMPLETED, detail.status());
		assertEquals("손샘물", detail.shopName());
		assertEquals(CDN + "/estimates/nail.jpg", detail.imageUrl());
		assertEquals(false, detail.extensionRequired());
		assertEquals(RemovalType.DIFFERENT_SALON, detail.removalType());
		assertEquals("투명한 핑크 시럽네일로 부탁드려요.", detail.customerRequest());
		assertEquals(ENDED, detail.startsAt());
		assertEquals(PRICE, detail.price());
		assertEquals(DURATION_MINUTES, detail.durationMinutes());
		assertNull(detail.deposit());
		assertNull(detail.cancelledBy());
		assertNull(detail.cancelReason());
	}

	// 취소된 예약이면 누가 왜 취소했는지 함께 보여주는지 확인한다.
	@Test
	void returnsCancelInfoOfCancelledReservation() {
		Reservation reservation = reservation(customer, ReservationStatus.CONFIRMED, UPCOMING);
		transactionTemplate.executeWithoutResult(tx -> entityManager.find(Reservation.class, reservation.getId())
			.cancel(ReservationStatus.CANCELLED, CancelledBy.ADMIN, "샵 사정으로 시술이 어렵습니다.", NOW));

		DetailResponse detail = service.getDetail(customer.getId(), reservation.getId());

		assertEquals(CancelledBy.ADMIN, detail.cancelledBy());
		assertEquals("샵 사정으로 시술이 어렵습니다.", detail.cancelReason());
	}

	// 지금 취소하면 환불받는지 알려주는지 확인한다. 입금이 확인됐고 환불 기한(시술 2일 전 23:59) 전이어야 한다.
	@ParameterizedTest
	@CsvSource({
		"REQUESTED, 2026-12-20T14:00, false",
		"DEPOSIT_PENDING, 2026-12-20T14:00, false",
		"DEPOSIT_CONFIRMED, 2026-12-14T00:00, true",
		"CONFIRMED, 2026-12-14T00:00, true",
		"DEPOSIT_CONFIRMED, 2026-12-13T23:30, false",
		"CONFIRMED, 2026-12-13T23:30, false",
		"CANCELLED, 2026-12-20T14:00, false"
	})
	void returnsWhetherRefundable(ReservationStatus status, LocalDateTime startsAt, boolean expected) {
		Reservation reservation = reservation(customer, status, startsAt);

		assertEquals(expected, service.getDetail(customer.getId(), reservation.getId()).refundable());
	}

	// 다른 고객의 예약이나 없는 예약은 찾을 수 없다고 응답하는지 확인한다.
	@Test
	void hidesReservationOfOtherCustomer() {
		Reservation others = reservation(user("박지우", AccountType.CUSTOMER), ReservationStatus.REQUESTED, UPCOMING);

		CustomException exception = assertThrows(CustomException.class,
			() -> service.getDetail(customer.getId(), others.getId()));

		assertEquals(ReservationErrorCode.RESERVATION_NOT_FOUND, exception.getErrorCode());
	}

	@Test
	void rejectsUnknownReservation() {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getDetail(customer.getId(), Long.MAX_VALUE));

		assertEquals(ReservationErrorCode.RESERVATION_NOT_FOUND, exception.getErrorCode());
	}

	private List<Long> ids(PastListResponse list) {
		return list.items().stream().map(PastListResponse.Item::reservationId).toList();
	}

	private User user(String name, AccountType accountType) {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("user-" + UUID.randomUUID())
			.name(name).accountType(accountType).build());
	}

	private void payment(Reservation reservation) {
		transactionTemplate.executeWithoutResult(tx -> entityManager.persist(ReservationPayment.builder()
			.reservation(entityManager.find(Reservation.class, reservation.getId())).depositPrice(20_000)
			.depositDueAt(DEPOSIT_DUE_AT).build()));
	}

	/** 견적 응답 작성 API가 아직 없어 가격과 소요 시간은 쿼리로 넣는다. */
	private Reservation reservation(User reservedBy, ReservationStatus status, LocalDateTime startsAt) {
		Estimate estimate = persist(Estimate.builder().user(reservedBy).estimateImageUrl("estimates/nail.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(NOW.plusHours(24))
			.extensionRequired(false).removalType(RemovalType.DIFFERENT_SALON)
			.customerRequest("투명한 핑크 시럽네일로 부탁드려요.").build());
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate).shop(shop)
			.status(EstimateResponseStatus.PENDING).build());
		transactionTemplate.executeWithoutResult(tx -> entityManager.createQuery("""
				update EstimateResponse r
				set r.status = :status, r.price = :price, r.durationTimes = :duration
				where r.id = :id
				""").setParameter("status", EstimateResponseStatus.PROPOSED).setParameter("price", PRICE)
			.setParameter("duration", DURATION_MINUTES).setParameter("id", response.getId()).executeUpdate());
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response)
			.designer(designer).startsAt(startsAt).endsAt(startsAt.plusHours(3)).build());
		return persist(Reservation.builder().user(reservedBy).estimateSchedule(schedule).status(status)
			.startsAt(startsAt).endsAt(startsAt.plusMinutes(DURATION_MINUTES)).build());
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
	@Import({CustomerReservationService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		CloudFrontImageUrlService cloudFrontImageUrlService() {
			return new CloudFrontImageUrlService(CDN);
		}

		@Bean
		Clock clock() {
			return Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
		}
	}
}
