package nailroad.domain.reservation.service;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.notification.entity.Notification;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.event.OpsMessageEvent;
import nailroad.domain.notification.repository.NotificationRepository;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationPaymentRepository;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.DesignerRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.code.BaseErrorCode;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.stubbing.Answer;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@SpringJUnitConfig(ReservationApprovalPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@RecordApplicationEvents
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.reservation.deposit-price=20000"
})
class ReservationApprovalPersistenceTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 14, 0);
	/** 시술은 내일 같은 시각에 시작한다. */
	private static final LocalDateTime STARTS_AT = NOW.plusDays(1);
	private static final int DURATION_MINUTES = 90;

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "reservation_approval_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private ReservationService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private ApplicationEvents events;
	@MockitoSpyBean
	private ReservationPaymentRepository payments;

	private User owner;
	private Shop shop;
	private Designer designer;
	private User customer;

	@BeforeEach
	void setUp() {
		owner = user("사장님", AccountType.SHOP_OWNER);
		shop = shop(owner);
		designer = persist(Designer.builder().shop(shop).name("수연").build());
		customer = user("김민지", AccountType.CUSTOMER);
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Notification", "ReservationPayment", "Reservation",
				"EstimateSchedule", "EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 승인하면 입금 대기가 되고, 예약금 20,000원과 승인 후 2시간인 입금 기한이 저장되는지 확인한다.
	@Test
	void approvesRequestedReservation() {
		Reservation reservation = reservation(ReservationStatus.REQUESTED, NOW.minusHours(1), STARTS_AT);

		service.approve(owner.getId(), reservation.getId());

		assertEquals(ReservationStatus.DEPOSIT_PENDING, reload(reservation).getStatus());
		ReservationPayment payment = payments.findById(reservation.getId()).orElseThrow();
		assertEquals(20_000, payment.getDepositPrice());
		assertEquals(NOW.plusHours(2), payment.getDepositDueAt());
		assertEquals(List.of(new Sent(customer.getId(), NotificationType.RESERVATION_DEPOSIT_PENDING,
			"예약 신청이 승인됐어요. 예약금을 입금해 주세요.", "손샘물 12월 13일(일)")), notificationsOf(reservation.getId()));
		assertEquals(List.of(new OpsMessageEvent("""
			**입금 확인이 필요해요**
			예약 번호: %d
			샵: 손샘물
			시술: 12월 13일(일) 14:00
			입금 기한: 12월 12일(토) 16:00""".formatted(reservation.getId()))),
			events.stream(OpsMessageEvent.class).toList());
	}

	// 거절하면 예약 불가가 되고, 앞뒤 공백을 뺀 거절 사유가 저장되는지 확인한다.
	@Test
	void rejectsRequestedReservationWithReason() {
		Reservation reservation = reservation(ReservationStatus.REQUESTED, NOW.minusHours(1), STARTS_AT);

		service.reject(owner.getId(), reservation.getId(), "  그날은 디자이너 휴무입니다.  ");

		Reservation rejected = reload(reservation);
		assertEquals(ReservationStatus.REJECTED, rejected.getStatus());
		assertEquals("그날은 디자이너 휴무입니다.", rejected.getRejectReason());
		assertTrue(payments.findById(reservation.getId()).isEmpty());
		assertEquals(List.of(new Sent(customer.getId(), NotificationType.RESERVATION_REJECTED, "예약 신청이 수락되지 않았어요",
			"손샘물 12월 13일(일)")), notificationsOf(reservation.getId()));
	}

	// 거절하면 고객이 그 견적서를 다시 고를 수 없도록 견적도 거절로 바뀌고, 승인하면 그대로인지 확인한다.
	@Test
	void declinesEstimateWhenReservationIsRejected() {
		Reservation rejected = reservation(ReservationStatus.REQUESTED, NOW.minusHours(1), STARTS_AT);
		Reservation approved = reservation(ReservationStatus.REQUESTED, NOW.minusHours(1), STARTS_AT);

		service.reject(owner.getId(), rejected.getId(), null);
		service.approve(owner.getId(), approved.getId());

		assertEquals(EstimateResponseStatus.DECLINED, estimateStatusOf(rejected));
		assertEquals(EstimateResponseStatus.PROPOSED, estimateStatusOf(approved));
	}

	// 거절 사유는 선택이라, 없거나 비어 있으면 사유 없이 거절되는지 확인한다.
	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = "   ")
	void rejectsWithoutReason(String reason) {
		Reservation reservation = reservation(ReservationStatus.REQUESTED, NOW.minusHours(1), STARTS_AT);

		service.reject(owner.getId(), reservation.getId(), reason);

		Reservation rejected = reload(reservation);
		assertEquals(ReservationStatus.REJECTED, rejected.getStatus());
		assertNull(rejected.getRejectReason());
	}

	// 예약 대기가 아닌 예약은 승인할 수 없고, 상태와 예약금 정보가 그대로인지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = "REQUESTED", mode = EnumSource.Mode.EXCLUDE)
	void refusesToApproveUnlessRequested(ReservationStatus status) {
		Reservation reservation = reservation(status, NOW.minusHours(1), STARTS_AT);

		assertRefused(reservation, status, ReservationErrorCode.INVALID_STATUS,
			() -> service.approve(owner.getId(), reservation.getId()));
	}

	// 예약 대기가 아닌 예약은 거절할 수 없는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = "REQUESTED", mode = EnumSource.Mode.EXCLUDE)
	void refusesToRejectUnlessRequested(ReservationStatus status) {
		Reservation reservation = reservation(status, NOW.minusHours(1), STARTS_AT);

		assertRefused(reservation, status, ReservationErrorCode.INVALID_STATUS,
			() -> service.reject(owner.getId(), reservation.getId(), "사유"));
	}

	// 신청 후 24시간이 되는 순간부터는 자동 취소 전이라도 승인·거절할 수 없는지 확인한다.
	@Test
	void refusesAfterTwentyFourHoursFromRequest() {
		Reservation reservation = reservation(ReservationStatus.REQUESTED, NOW.minusHours(24), STARTS_AT);

		assertRefused(reservation, ReservationStatus.REQUESTED, ReservationErrorCode.DECISION_EXPIRED,
			() -> service.approve(owner.getId(), reservation.getId()));
		assertRefused(reservation, ReservationStatus.REQUESTED, ReservationErrorCode.DECISION_EXPIRED,
			() -> service.reject(owner.getId(), reservation.getId(), null));
	}

	// 신청 후 24시간이 되기 직전에는 승인할 수 있는지 확인한다.
	@Test
	void approvesJustBeforeTwentyFourHours() {
		Reservation reservation = reservation(ReservationStatus.REQUESTED, NOW.minusHours(24).plusMinutes(1),
			STARTS_AT);

		service.approve(owner.getId(), reservation.getId());

		assertEquals(ReservationStatus.DEPOSIT_PENDING, reload(reservation).getStatus());
	}

	// 시술 시작 시각이 되면 24시간 안이라도 승인·거절할 수 없는지 확인한다.
	@Test
	void refusesOnceServiceStarts() {
		Reservation reservation = reservation(ReservationStatus.REQUESTED, NOW.minusHours(1), NOW);

		assertRefused(reservation, ReservationStatus.REQUESTED, ReservationErrorCode.DECISION_EXPIRED,
			() -> service.approve(owner.getId(), reservation.getId()));
		assertRefused(reservation, ReservationStatus.REQUESTED, ReservationErrorCode.DECISION_EXPIRED,
			() -> service.reject(owner.getId(), reservation.getId(), null));
	}

	// 다른 샵의 예약이나 없는 예약은 찾을 수 없다고 응답하는지 확인한다.
	@Test
	void refusesReservationOfOtherShop() {
		User otherOwner = user("다른 사장님", AccountType.SHOP_OWNER);
		Shop otherShop = shop(otherOwner);
		Designer otherDesigner = persist(Designer.builder().shop(otherShop).name("다른 디자이너").build());
		Reservation reservation = reservation(otherShop, otherDesigner, ReservationStatus.REQUESTED,
			NOW.minusHours(1), STARTS_AT);

		assertRefused(reservation, ReservationStatus.REQUESTED, ReservationErrorCode.RESERVATION_NOT_FOUND,
			() -> service.approve(owner.getId(), reservation.getId()));
		assertRefused(reservation, ReservationStatus.REQUESTED, ReservationErrorCode.RESERVATION_NOT_FOUND,
			() -> service.reject(owner.getId(), reservation.getId(), null));
		CustomException unknown = assertThrows(CustomException.class,
			() -> service.approve(owner.getId(), Long.MAX_VALUE));
		assertEquals(ReservationErrorCode.RESERVATION_NOT_FOUND, unknown.getErrorCode());
	}

	// 같은 예약을 동시에 두 번 승인해도 한 번만 승인되고, 나머지는 이미 처리된 예약이라고 응답하는지 확인한다.
	// 첫 승인은 예약금 저장 직전에 두 번째 승인이 같은 곳에 도착하기를 최대 1초 기다린다.
	// 예약을 잠그지 않으면 두 승인이 모두 예약 대기를 보고 예약금을 각각 저장하려 한다.
	@Test
	void approvesOnceForConcurrentApprovals() throws Exception {
		Reservation reservation = reservation(ReservationStatus.REQUESTED, NOW.minusHours(1), STARTS_AT);
		CountDownLatch firstSaving = new CountDownLatch(1);
		CountDownLatch secondSaving = new CountDownLatch(1);
		AtomicInteger saves = new AtomicInteger();
		Answer<?> realRepository = mockingDetails(payments).getMockCreationSettings().getDefaultAnswer();
		doAnswer(invocation -> {
			if (saves.incrementAndGet() == 1) {
				firstSaving.countDown();
				secondSaving.await(1, TimeUnit.SECONDS);
			} else {
				secondSaving.countDown();
			}
			return realRepository.answer(invocation);
		}).when(payments).save(any());

		ExecutorService executor = Executors.newFixedThreadPool(2);
		List<Throwable> failures;
		try {
			Future<?> first = executor.submit(() -> service.approve(owner.getId(), reservation.getId()));
			assertTrue(firstSaving.await(5, TimeUnit.SECONDS));
			Future<?> second = executor.submit(() -> service.approve(owner.getId(), reservation.getId()));
			failures = Stream.of(first, second).map(future -> {
				try {
					future.get(10, TimeUnit.SECONDS);
					return null;
				} catch (ExecutionException exception) {
					return exception.getCause();
				} catch (Exception exception) {
					throw new IllegalStateException(exception);
				}
			}).filter(Objects::nonNull).toList();
		} finally {
			executor.shutdownNow();
		}

		assertEquals(1, failures.size());
		CustomException failure = assertInstanceOf(CustomException.class, failures.getFirst());
		assertEquals(ReservationErrorCode.INVALID_STATUS, failure.getErrorCode());
		assertEquals(ReservationStatus.DEPOSIT_PENDING, reload(reservation).getStatus());
		assertEquals(1, payments.count());
	}

	/** 처리를 거부하고, 예약 상태와 예약금 정보가 바뀌지 않았는지 확인한다. */
	private void assertRefused(Reservation reservation, ReservationStatus unchangedStatus, BaseErrorCode errorCode,
		Executable action) {
		CustomException exception = assertThrows(CustomException.class, action);
		assertEquals(errorCode, exception.getErrorCode());
		assertEquals(unchangedStatus, reload(reservation).getStatus());
		assertTrue(payments.findById(reservation.getId()).isEmpty());
		assertEquals(List.of(), notificationsOf(reservation.getId()));
	}

	/** 이 예약으로 보낸 알림을 받는 사람, 타입, 제목, 본문으로 모은다. */
	private List<Sent> notificationsOf(Long reservationId) {
		return Objects.requireNonNull(transactionTemplate.execute(status -> entityManager.createQuery(
				"select n from Notification n where n.targetId = :id order by n.id", Notification.class)
			.setParameter("id", reservationId).getResultStream()
			.map(n -> new Sent(n.getUser().getId(), n.getType(), n.getTitle(), n.getBody())).toList()));
	}

	private record Sent(Long receiverId, NotificationType type, String title, String body) {
	}

	private Reservation reload(Reservation reservation) {
		return Objects.requireNonNull(transactionTemplate.execute(
			status -> entityManager.find(Reservation.class, reservation.getId())));
	}

	private EstimateResponseStatus estimateStatusOf(Reservation reservation) {
		return transactionTemplate.execute(status -> entityManager.find(Reservation.class, reservation.getId())
			.getEstimateSchedule().getEstimateResponse().getStatus());
	}

	private User user(String name, AccountType accountType) {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("user-" + UUID.randomUUID())
			.name(name).accountType(accountType).build());
	}

	private Shop shop(User shopOwner) {
		return persist(Shop.builder().user(shopOwner).shopName("손샘물").shopAddress("서울특별시 서대문구 이대로 21")
			.approvalStatus(ShopApprovalStatus.APPROVED).build());
	}

	private Reservation reservation(ReservationStatus status, LocalDateTime requestedAt, LocalDateTime startsAt) {
		return reservation(shop, designer, status, requestedAt, startsAt);
	}

	/**
	 * 견적 응답 작성 API가 아직 없어 소요 시간은 쿼리로 넣는다.
	 * 신청 시각(createdAt)은 저장 시점의 실제 시각이 들어가므로, 고정한 지금 시각 기준으로 쿼리로 다시 정한다.
	 */
	private Reservation reservation(Shop reservedShop, Designer reservedDesigner, ReservationStatus status,
		LocalDateTime requestedAt, LocalDateTime startsAt) {
		Estimate estimate = persist(Estimate.builder().user(customer).estimateImageUrl("estimates/nail.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(requestedAt.plusHours(24))
			.extensionRequired(false).removalType(RemovalType.NONE).customerRequest("참고사항").build());
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate).shop(reservedShop)
			.status(EstimateResponseStatus.PENDING).build());
		transactionTemplate.executeWithoutResult(tx -> entityManager.createQuery("""
				update EstimateResponse r
				set r.status = :status, r.price = 68000, r.durationTimes = :duration
				where r.id = :id
				""").setParameter("status", EstimateResponseStatus.PROPOSED).setParameter("duration", DURATION_MINUTES)
			.setParameter("id", response.getId()).executeUpdate());
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response)
			.designer(reservedDesigner).startsAt(startsAt).endsAt(startsAt.plusHours(3)).build());
		Reservation reservation = persist(Reservation.builder().user(customer).estimateSchedule(schedule)
			.status(status).startsAt(startsAt).endsAt(startsAt.plusMinutes(DURATION_MINUTES)).build());
		transactionTemplate.executeWithoutResult(tx -> entityManager
			.createQuery("update Reservation r set r.createdAt = :requestedAt where r.id = :id")
			.setParameter("requestedAt", requestedAt).setParameter("id", reservation.getId()).executeUpdate());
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
	@EntityScan(basePackageClasses = {Notification.class, Reservation.class, Estimate.class, Shop.class, User.class, Design.class})
	@EnableJpaRepositories(basePackageClasses = {NotificationRepository.class, ReservationRepository.class, EstimateScheduleRepository.class,
		DesignerRepository.class, UserRepository.class})
	@Import({NotificationService.class, ReservationService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		Clock clock() {
			return Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
		}
	}
}
