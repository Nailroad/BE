package nailroad.domain.reservation.service;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.EnumSet;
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
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.notification.entity.Notification;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.repository.NotificationRepository;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.DesignerRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

@SpringJUnitConfig(ReservationAutoProcessPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.reservation.deposit-price=20000"
})
class ReservationAutoProcessPersistenceTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 14, 0);
	/** 아직 시술 전인 예약의 시작 시각 */
	private static final LocalDateTime UPCOMING = NOW.plusDays(1);
	private static final int DURATION_MINUTES = 90;

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "reservation_auto_process_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private ReservationService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private PlatformTransactionManager transactionManager;
	@MockitoSpyBean
	private NotificationService notificationService;

	private User customer;
	private User owner;
	private Shop shop;
	private Designer designer;

	@BeforeEach
	void setUp() {
		customer = persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("customer")
			.name("김민지").accountType(AccountType.CUSTOMER).build());
		owner = persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("owner")
			.name("사장님").accountType(AccountType.SHOP_OWNER).build());
		shop = persist(Shop.builder().user(owner).shopName("손샘물").shopAddress("서울특별시 서대문구 이대로 21")
			.approvalStatus(ShopApprovalStatus.APPROVED).build());
		designer = persist(Designer.builder().shop(shop).name("수연").build());
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Notification", "ReservationPayment", "Reservation",
				"EstimateSchedule", "EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 신청 후 24시간이 되는 순간 사장님이 처리하지 않은 예약은 시스템이 취소하고, 직전인 예약은 그대로 두는지 확인한다.
	@Test
	void cancelsRequestNotDecidedWithinTwentyFourHours() {
		Reservation expired = reservation(ReservationStatus.REQUESTED, NOW.minusHours(24), UPCOMING);
		Reservation waiting = reservation(ReservationStatus.REQUESTED, NOW.minusHours(24).plusMinutes(1), UPCOMING);

		service.processOverdue();

		assertCancelled(expired, ReservationStatus.CANCELLED, ReservationService.DECISION_EXPIRED_REASON, "12월 13일(일)");
		assertUnchanged(waiting, ReservationStatus.REQUESTED);
	}

	// 입금 기한이 되는 순간 입금 확인이 안 된 예약은 미입금 취소하고, 기한 전인 예약은 그대로 두는지 확인한다.
	@Test
	void cancelsUnpaidReservationAtDepositDue() {
		Reservation unpaid = reservation(ReservationStatus.DEPOSIT_PENDING, NOW.minusHours(3), UPCOMING);
		payment(unpaid, NOW);
		Reservation waiting = reservation(ReservationStatus.DEPOSIT_PENDING, NOW.minusHours(1), UPCOMING);
		payment(waiting, NOW.plusMinutes(1));

		service.processOverdue();

		assertCancelled(unpaid, ReservationStatus.CANCELLED_UNPAID, ReservationService.DEPOSIT_EXPIRED_REASON,
			"12월 13일(일)");
		assertUnchanged(waiting, ReservationStatus.DEPOSIT_PENDING);
	}

	// 시술 시작 시각까지 확정되지 않은 예약은 각 단계의 기한이 남아 있어도 취소하는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"REQUESTED", "DEPOSIT_PENDING", "DEPOSIT_CONFIRMED"})
	void cancelsUnconfirmedReservationAtServiceStart(ReservationStatus status) {
		Reservation started = reservation(status, NOW.minusHours(1), NOW);
		payment(started, NOW.plusHours(1));
		Reservation upcoming = reservation(status, NOW.minusHours(1), NOW.plusMinutes(1));
		payment(upcoming, NOW.plusHours(1));

		service.processOverdue();

		assertCancelled(started, ReservationStatus.CANCELLED, ReservationService.NOT_CONFIRMED_REASON, "12월 12일(토)");
		assertUnchanged(upcoming, status);
	}

	// 신청 후 24시간도 지나고 시술도 시작된 예약은 먼저 지난 기한인 미승인 사유로 취소하는지 확인한다.
	@Test
	void cancelsWithDecisionReasonWhenBothDeadlinesPassed() {
		Reservation reservation = reservation(ReservationStatus.REQUESTED, NOW.minusHours(25), NOW.minusHours(1));

		service.processOverdue();

		assertCancelled(reservation, ReservationStatus.CANCELLED, ReservationService.DECISION_EXPIRED_REASON,
			"12월 12일(토)");
	}

	// 확정 예약은 시술 종료 시각이 되는 순간 시술 완료가 되고, 끝나기 전인 예약은 그대로 두는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"CONFIRMED", "CHANGED"})
	void completesConfirmedReservationAtEndTime(ReservationStatus status) {
		Reservation ended = reservation(status, NOW.minusDays(3), NOW.minusMinutes(DURATION_MINUTES));
		Reservation inService = reservation(status, NOW.minusDays(3), NOW.minusMinutes(DURATION_MINUTES - 1));

		service.processOverdue();

		assertUnchanged(ended, ReservationStatus.COMPLETED);
		assertUnchanged(inService, status);
	}

	// 이미 끝난 예약은 날짜가 지났어도 다시 처리하지 않는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"REJECTED", "CANCELLED", "CANCELLED_UNPAID", "COMPLETED"})
	void leavesClosedReservationUntouched(ReservationStatus status) {
		Reservation reservation = reservation(status, NOW.minusDays(3), NOW.minusDays(1));

		service.processOverdue();

		assertUnchanged(reservation, status);
	}

	// 한 예약이 실패하면 그 예약만 되돌리고, 같은 기한과 다른 기한의 나머지 예약은 처리하는지 확인한다.
	@Test
	void processesOthersWhenOneFails() {
		Reservation broken = reservation(ReservationStatus.REQUESTED, NOW.minusHours(24), UPCOMING);
		Reservation expired = reservation(ReservationStatus.REQUESTED, NOW.minusHours(24), UPCOMING);
		Reservation ended = reservation(ReservationStatus.CONFIRMED, NOW.minusDays(3), NOW.minusDays(1));
		doThrow(new IllegalStateException("알림 저장 실패")).when(notificationService)
			.notify(any(), any(), any(), any(), eq(broken.getId()));

		service.processOverdue();

		assertUnchanged(broken, ReservationStatus.REQUESTED);
		assertCancelled(expired, ReservationStatus.CANCELLED, ReservationService.DECISION_EXPIRED_REASON, "12월 13일(일)");
		assertUnchanged(ended, ReservationStatus.COMPLETED);
	}

	// 다른 예약을 처리하는 사이 사장님이 승인한 예약은 취소하지 않는지 확인한다.
	@Test
	void skipsReservationDecidedMeanwhile() {
		Reservation first = reservation(ReservationStatus.REQUESTED, NOW.minusHours(24), UPCOMING);
		Reservation second = reservation(ReservationStatus.REQUESTED, NOW.minusHours(24), UPCOMING);
		TransactionTemplate ownerTransaction = new TransactionTemplate(transactionManager);
		ownerTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		doAnswer(invocation -> {
			Long otherId = first.getId().equals(invocation.getArgument(4)) ? second.getId() : first.getId();
			ownerTransaction.executeWithoutResult(status -> {
				Reservation other = entityManager.find(Reservation.class, otherId);
				if (other.getStatus() == ReservationStatus.REQUESTED) {
					other.approve();
				}
			});
			return invocation.callRealMethod();
		}).when(notificationService).notify(any(), any(), any(), any(), any());

		service.processOverdue();

		assertEquals(EnumSet.of(ReservationStatus.CANCELLED, ReservationStatus.DEPOSIT_PENDING),
			EnumSet.of(reload(first).getStatus(), reload(second).getStatus()));
	}

	// 내일(00:00부터 24시간) 시작하는 확정 예약의 고객에게만 시술 전날 알림을 보내는지 확인한다.
	@Test
	void remindsCustomersOfReservationsStartingTomorrow() {
		LocalDateTime tomorrow = NOW.toLocalDate().plusDays(1).atStartOfDay();
		Reservation today = reservation(ReservationStatus.CONFIRMED, NOW.minusDays(1), tomorrow.minusMinutes(30));
		Reservation first = reservation(ReservationStatus.CONFIRMED, NOW.minusDays(1), tomorrow);
		Reservation last = reservation(ReservationStatus.CONFIRMED, NOW.minusDays(1), tomorrow.plusMinutes(1410));
		Reservation dayAfter = reservation(ReservationStatus.CONFIRMED, NOW.minusDays(1), tomorrow.plusDays(1));

		service.remindTomorrow();

		List<Sent> reminder = List.of(new Sent(customer.getId(), NotificationType.RESERVATION_REMINDER,
			"내일 네일 예약이 있어요", "손샘물 12월 13일(일)"));
		assertEquals(reminder, notificationsOf(first.getId()));
		assertEquals(reminder, notificationsOf(last.getId()));
		assertEquals(List.of(), notificationsOf(today.getId()));
		assertEquals(List.of(), notificationsOf(dayAfter.getId()));
	}

	// 확정되지 않았거나 이미 끝난 예약은 내일 시작해도 시술 전날 알림을 보내지 않는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"CONFIRMED", "CHANGED"}, mode = EnumSource.Mode.EXCLUDE)
	void doesNotRemindUnlessConfirmed(ReservationStatus status) {
		Reservation reservation = reservation(status, NOW.minusHours(1), UPCOMING);

		service.remindTomorrow();

		assertEquals(List.of(), notificationsOf(reservation.getId()));
	}

	/** 시스템 취소 정보가 저장되고, 고객과 사장님 모두에게 취소 알림을 보냈는지 확인한다. */
	private void assertCancelled(Reservation reservation, ReservationStatus status, String reason, String day) {
		Reservation cancelled = reload(reservation);
		assertEquals(status, cancelled.getStatus());
		assertEquals(CancelledBy.SYSTEM, cancelled.getCancelledBy());
		assertEquals(reason, cancelled.getCancelReason());
		assertEquals(NOW, cancelled.getCancelledAt());
		assertEquals(List.of(
			new Sent(customer.getId(), NotificationType.RESERVATION_CANCELLED, "예약이 취소되었어요", "손샘물 " + day),
			new Sent(owner.getId(), NotificationType.RESERVATION_CANCELLED, "예약이 취소되었어요", "김민지 " + day)),
			notificationsOf(reservation.getId()));
	}

	/** 상태가 기대한 값이고, 취소 정보와 알림은 없는지 확인한다. */
	private void assertUnchanged(Reservation reservation, ReservationStatus status) {
		Reservation reloaded = reload(reservation);
		assertEquals(status, reloaded.getStatus());
		assertNull(reloaded.getCancelledBy());
		assertNull(reloaded.getCancelledAt());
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

	/**
	 * 견적 응답 작성 API가 아직 없어 소요 시간은 쿼리로 넣는다.
	 * 신청 시각(createdAt)은 저장 시점의 실제 시각이 들어가므로, 고정한 지금 시각 기준으로 쿼리로 다시 정한다.
	 */
	private Reservation reservation(ReservationStatus status, LocalDateTime requestedAt, LocalDateTime startsAt) {
		Estimate estimate = persist(Estimate.builder().user(customer).estimateImageUrl("estimates/nail.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(requestedAt.plusHours(24))
			.extensionRequired(false).removalType(RemovalType.NONE).customerRequest("참고사항").build());
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate).shop(shop)
			.status(EstimateResponseStatus.PENDING).build());
		transactionTemplate.executeWithoutResult(tx -> entityManager.createQuery("""
				update EstimateResponse r
				set r.status = :status, r.price = 68000, r.durationTimes = :duration
				where r.id = :id
				""").setParameter("status", EstimateResponseStatus.PROPOSED).setParameter("duration", DURATION_MINUTES)
			.setParameter("id", response.getId()).executeUpdate());
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response)
			.designer(designer).startsAt(startsAt).endsAt(startsAt.plusHours(3)).build());
		Reservation reservation = persist(Reservation.builder().user(customer).estimateSchedule(schedule)
			.status(status).startsAt(startsAt).endsAt(startsAt.plusMinutes(DURATION_MINUTES)).build());
		transactionTemplate.executeWithoutResult(tx -> entityManager
			.createQuery("update Reservation r set r.createdAt = :requestedAt where r.id = :id")
			.setParameter("requestedAt", requestedAt).setParameter("id", reservation.getId()).executeUpdate());
		return reservation;
	}

	private void payment(Reservation reservation, LocalDateTime depositDueAt) {
		transactionTemplate.executeWithoutResult(status -> entityManager.persist(ReservationPayment.builder()
			.reservation(entityManager.find(Reservation.class, reservation.getId()))
			.depositPrice(20_000).depositDueAt(depositDueAt).build()));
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
