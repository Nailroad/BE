package nailroad.domain.admin.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.Payment;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ReservationDetail;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ReservationItem;
import nailroad.domain.admin.enums.AdminReservationTab;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.CancelledBy;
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
import org.hibernate.Hibernate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

@SpringJUnitConfig(AdminReservationQueryPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class AdminReservationQueryPersistenceTest {

	/** 사장님이 제안한 일정: 12월 12일 12:00~15:00, 시술 90분, 가격 68,000원 */
	private static final LocalDateTime STARTS_AT = LocalDateTime.of(2026, 12, 12, 12, 0);
	private static final int DURATION_MINUTES = 90;
	private static final int PRICE = 68_000;
	private static final LocalDateTime VERIFIED_AT = LocalDateTime.of(2026, 12, 10, 15, 0);
	private static final String CDN = "https://cdn.example.com";
	private static final AtomicInteger PHONES = new AtomicInteger();

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "admin_reservation_query_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private AdminReservationService service;
	@Autowired
	private ReservationRepository reservationRepository;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("ReservationPayment", "Reservation", "EstimateSchedule",
				"EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 모든 샵의 예약을 최근에 신청한 순서로, 고객 이름, 샵 이름, 시술 일시, 견적 금액, 상태와 함께 보여주는지 확인한다.
	@Test
	void listsEveryShopsReservationsNewestFirst() {
		Reservation first = reservation("김민지", "손샘물", ReservationStatus.CONFIRMED);
		Reservation second = reservation("박지우", "오늘네일", ReservationStatus.REQUESTED);

		ListResponse list = service.getList(null, null, null);

		assertEquals(List.of(new ReservationItem(second.getId(), "박지우", "오늘네일", STARTS_AT, PRICE,
				ReservationStatus.REQUESTED),
			new ReservationItem(first.getId(), "김민지", "손샘물", STARTS_AT, PRICE, ReservationStatus.CONFIRMED)),
			list.items());
		assertFalse(list.hasNext());
		assertNull(list.nextCursor());
	}

	// 탭마다 정해진 상태의 예약만 보여주는지 확인한다.
	@Test
	void filtersByTab() {
		Map<ReservationStatus, Long> idsByStatus = EnumSet.allOf(ReservationStatus.class).stream()
			.collect(Collectors.toMap(status -> status, status -> reservation("김민지", "손샘물", status).getId()));

		assertEquals(Set.of(ReservationStatus.REQUESTED), statuses(AdminReservationTab.REQUESTED, idsByStatus));
		assertEquals(Set.of(ReservationStatus.DEPOSIT_PENDING, ReservationStatus.DEPOSIT_CONFIRMED),
			statuses(AdminReservationTab.CONFIRM_PENDING, idsByStatus));
		assertEquals(Set.of(ReservationStatus.CONFIRMED, ReservationStatus.CHANGE_REQUESTED, ReservationStatus.CHANGED),
			statuses(AdminReservationTab.CONFIRMED, idsByStatus));
		assertEquals(Set.of(ReservationStatus.COMPLETED, ReservationStatus.CANCELLED,
			ReservationStatus.CANCELLED_UNPAID, ReservationStatus.REJECTED), statuses(AdminReservationTab.CLOSED,
			idsByStatus));
		assertEquals(EnumSet.allOf(ReservationStatus.class), statuses(null, idsByStatus));
	}

	// cursor보다 먼저 신청한 예약부터 size만큼 보여주고, 다음 페이지 여부와 cursor를 알려주는지 확인한다.
	@Test
	void pagesByCursor() {
		Reservation first = reservation("김민지", "손샘물", ReservationStatus.REQUESTED);
		Reservation second = reservation("박지우", "손샘물", ReservationStatus.REQUESTED);
		Reservation third = reservation("이서연", "손샘물", ReservationStatus.REQUESTED);

		ListResponse firstPage = service.getList(null, null, 2);
		ListResponse secondPage = service.getList(null, firstPage.nextCursor(), 2);

		assertEquals(List.of(third.getId(), second.getId()), ids(firstPage));
		assertTrue(firstPage.hasNext());
		assertEquals(second.getId(), firstPage.nextCursor());
		assertEquals(List.of(first.getId()), ids(secondPage));
		assertFalse(secondPage.hasNext());
	}

	// 목록 쿼리가 고객, 일정, 견적 응답, 샵을 함께 가져와 예약마다 다시 조회하지 않는지 확인한다.
	@Test
	void fetchesListDataWithThePage() {
		reservation("김민지", "손샘물", ReservationStatus.REQUESTED);

		Boolean loaded = transactionTemplate.execute(status -> reservationRepository.findAdminPage(
				EnumSet.allOf(ReservationStatus.class), Long.MAX_VALUE, PageRequest.ofSize(20)).stream()
			.allMatch(reservation -> Hibernate.isInitialized(reservation.getUser())
				&& Hibernate.isInitialized(reservation.getEstimateSchedule().getEstimateResponse())
				&& Hibernate.isInitialized(reservation.getEstimateSchedule().getEstimateResponse().getShop())));

		assertTrue(loaded);
	}

	// size가 1~100 밖이거나 cursor가 1보다 작으면 잘못된 요청으로 거절하는지 확인한다.
	@ParameterizedTest
	@CsvSource(value = {"null, 0", "null, 101", "0, 20"}, nullValues = "null")
	void refusesInvalidPaging(Long cursor, Integer size) {
		assertEquals(GlobalErrorCode.BAD_REQUEST,
			assertThrows(CustomException.class, () -> service.getList(null, cursor, size)).getErrorCode());
	}

	// 상세에 고객과 샵 연락처, 디자이너, 시술 정보, 견적 요청 내용, 입금 확인과 송금 기록, 취소 주체와 사유를 담는지 확인한다.
	@Test
	void showsDetailWithPaymentAndCancel() {
		Reservation reservation = reservation("김민지", "손샘물", ReservationStatus.DEPOSIT_CONFIRMED);
		transactionTemplate.executeWithoutResult(status -> {
			ReservationPayment payment = ReservationPayment.builder()
				.reservation(entityManager.find(Reservation.class, reservation.getId())).depositPrice(20_000)
				.depositDueAt(VERIFIED_AT.plusHours(1)).build();
			payment.verifyDeposit(100, VERIFIED_AT);
			entityManager.persist(payment);
			entityManager.find(Reservation.class, reservation.getId())
				.cancel(ReservationStatus.CANCELLED, CancelledBy.ADMIN, "운영 사정", VERIFIED_AT.plusDays(1));
		});

		assertEquals(new ReservationDetail(reservation.getId(), ReservationStatus.CANCELLED, "김민지",
			reservation.getUser().getPhone(), "손샘물", "02-123-4567", "수연", STARTS_AT, PRICE, DURATION_MINUTES,
			reservation.getEstimateSchedule().getEstimateResponse().getEstimate().getId(),
			CDN + "/estimates/nail.jpg", true, 2, RemovalType.DIFFERENT_SALON, List.of(RemovalItem.GEL), "광택감은 살려주세요",
			new Payment(VERIFIED_AT, 100, 19_900, VERIFIED_AT), CancelledBy.ADMIN, "운영 사정", null), service.getDetail(reservation.getId()));
	}

	// 예약금 기록이 없는 예약은 입금, 송금 항목이 비어 있고, 거절한 예약은 예약 불가 사유를 담는지 확인한다.
	@Test
	void showsRejectReasonWithoutPayment() {
		Reservation reservation = reservation("김민지", "손샘물", ReservationStatus.REQUESTED);
		transactionTemplate.executeWithoutResult(status ->
			entityManager.find(Reservation.class, reservation.getId()).reject("그날은 예약이 꽉 찼어요"));

		ReservationDetail detail = service.getDetail(reservation.getId());

		assertEquals(ReservationStatus.REJECTED, detail.status());
		assertEquals("그날은 예약이 꽉 찼어요", detail.rejectReason());
		assertNull(detail.payment());
		assertNull(detail.cancelledBy());
	}

	// 상세 쿼리가 고객, 디자이너, 견적, 견적 응답, 샵을 함께 가져오는지 확인한다.
	@Test
	void fetchesDetailDataWithTheReservation() {
		Reservation saved = reservation("김민지", "손샘물", ReservationStatus.REQUESTED);

		Boolean loaded = transactionTemplate.execute(status -> reservationRepository.findAdminDetail(saved.getId())
			.map(reservation -> Hibernate.isInitialized(reservation.getUser())
				&& Hibernate.isInitialized(reservation.getEstimateSchedule().getDesigner())
				&& Hibernate.isInitialized(reservation.getEstimateSchedule().getEstimateResponse().getEstimate())
				&& Hibernate.isInitialized(reservation.getEstimateSchedule().getEstimateResponse().getShop()))
			.orElse(false));

		assertTrue(loaded);
	}

	// 없는 예약이면 404를 내는지 확인한다.
	@Test
	void refusesUnknownReservation() {
		assertEquals(ReservationErrorCode.RESERVATION_NOT_FOUND,
			assertThrows(CustomException.class, () -> service.getDetail(Long.MAX_VALUE)).getErrorCode());
	}

	private Set<ReservationStatus> statuses(AdminReservationTab tab, Map<ReservationStatus, Long> idsByStatus) {
		Set<Long> ids = Set.copyOf(ids(service.getList(tab, null, 100)));
		return idsByStatus.entrySet().stream().filter(entry -> ids.contains(entry.getValue()))
			.map(Map.Entry::getKey).collect(Collectors.toSet());
	}

	private List<Long> ids(ListResponse list) {
		return list.items().stream().map(ReservationItem::reservationId).toList();
	}

	/** 견적 응답 작성 API를 거치지 않고 가격과 소요 시간은 쿼리로 넣는다. */
	private Reservation reservation(String customerName, String shopName, ReservationStatus status) {
		User customer = persist(user(customerName, AccountType.CUSTOMER, "010%08d".formatted(PHONES.incrementAndGet())));
		Shop shop = persist(Shop.builder().user(persist(user("사장님", AccountType.SHOP_OWNER, null))).shopName(shopName)
			.shopPhone("02-123-4567").shopAddress("서울특별시 서대문구 이대로 21").approvalStatus(ShopApprovalStatus.APPROVED).build());
		Designer designer = persist(Designer.builder().shop(shop).name("수연").build());
		Estimate estimate = persist(Estimate.builder().user(customer).estimateImageUrl("estimates/nail.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(STARTS_AT)
			.extensionRequired(true).extensionCount(2).removalType(RemovalType.DIFFERENT_SALON)
			.removalItems(List.of(RemovalItem.GEL)).customerRequest("광택감은 살려주세요").build());
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate).shop(shop)
			.status(EstimateResponseStatus.PENDING).build());
		transactionTemplate.executeWithoutResult(tx -> entityManager.createQuery("""
				update EstimateResponse r
				set r.status = :status, r.price = :price, r.durationTimes = :duration
				where r.id = :id
				""").setParameter("status", EstimateResponseStatus.PROPOSED).setParameter("price", PRICE)
			.setParameter("duration", DURATION_MINUTES).setParameter("id", response.getId()).executeUpdate());
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response).designer(designer)
			.startsAt(STARTS_AT).endsAt(STARTS_AT.plusHours(3)).build());
		return persist(Reservation.builder().user(customer).estimateSchedule(schedule).status(status)
			.startsAt(STARTS_AT).endsAt(STARTS_AT.plusMinutes(DURATION_MINUTES)).build());
	}

	private static User user(String name, AccountType accountType, String phone) {
		return User.builder().authProvider(AuthProvider.KAKAO).providerUserId(UUID.randomUUID().toString()).name(name)
			.phone(phone).accountType(accountType).build();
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
	@Import({AdminReservationService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		Clock clock() {
			return Clock.system(ZoneId.of("Asia/Seoul"));
		}

		@Bean
		CloudFrontImageUrlService cloudFrontImageUrlService() {
			return new CloudFrontImageUrlService(CDN);
		}
	}
}
