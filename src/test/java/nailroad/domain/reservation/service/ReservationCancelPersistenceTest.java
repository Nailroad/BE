package nailroad.domain.reservation.service;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.request.RefundAccountRequest;
import nailroad.domain.reservation.dto.response.ReservationCancelResponse;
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
import nailroad.global.code.BaseErrorCode;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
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

/** 고객의 예약 취소와 환불 계좌 입력, 관리자의 예약 취소를 확인한다. */
@SpringJUnitConfig(ReservationCancelPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.reservation.deposit-price=20000"
})
class ReservationCancelPersistenceTest {

	/** 지금은 12월 12일 14:00이다. */
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 14, 0);
	/** 12월 14일 시술은 12월 12일 23:59까지 취소하면 환불받는다. */
	private static final LocalDateTime REFUNDABLE_STARTS_AT = LocalDateTime.of(2026, 12, 14, 0, 0);
	/** 12월 13일 시술은 환불 기한(12월 11일 23:59)이 지났다. */
	private static final LocalDateTime NON_REFUNDABLE_STARTS_AT = LocalDateTime.of(2026, 12, 13, 23, 30);
	private static final RefundAccountRequest REFUND_ACCOUNT = new RefundAccountRequest("국민은행", "12345678901234",
		"김민지");

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "reservation_cancel_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private ReservationService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private User owner;
	private Shop shop;
	private Designer designer;
	private User customer;

	@BeforeEach
	void setUp() {
		owner = user("사장님", AccountType.SHOP_OWNER);
		shop = persist(Shop.builder().user(owner).shopName("손샘물")
			.shopAddress("서울특별시 서대문구 이대로 21").approvalStatus(ShopApprovalStatus.APPROVED).build());
		designer = persist(Designer.builder().shop(shop).name("수연").build());
		customer = user("김민지", AccountType.CUSTOMER);
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Notification", "ReservationPayment", "Reservation",
				"EstimateSchedule", "EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 고객이 취소하면 취소 상태가 되고, 취소한 주체와 시각이 저장되며 사유는 비어 있는지 확인한다.
	// 사장님께는 고객 이름과 시술 날짜를 담은 취소 알림을 보낸다.
	@Test
	void cancelsReservation() {
		Reservation reservation = reservation(customer, ReservationStatus.REQUESTED, NON_REFUNDABLE_STARTS_AT);

		ReservationCancelResponse response = service.cancel(customer.getId(), reservation.getId(), null);

		assertEquals(reservation.getId(), response.reservationId());
		Reservation cancelled = reload(reservation);
		assertEquals(ReservationStatus.CANCELLED, cancelled.getStatus());
		assertEquals(CancelledBy.CUSTOMER, cancelled.getCancelledBy());
		assertEquals(NOW, cancelled.getCancelledAt());
		assertNull(cancelled.getCancelReason());
		assertEquals(List.of(new Sent(owner.getId(), NotificationType.RESERVATION_CANCELLED, "예약이 취소되었어요",
			"김민지 12월 13일(일)")), notificationsOf(reservation));
	}

	// 입금 확인 후 환불 기한 전이면 환불 계좌를 저장하고 취소하는지 확인한다. 사장님 확정 여부와는 관계없다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"DEPOSIT_CONFIRMED", "CONFIRMED"})
	void cancelsWithRefundAccount(ReservationStatus status) {
		Reservation reservation = reservation(customer, status, REFUNDABLE_STARTS_AT);
		persist(ReservationPayment.builder().reservation(reservation).depositPrice(20_000)
			.depositDueAt(NOW.plusHours(1)).build());

		assertTrue(service.cancel(customer.getId(), reservation.getId(), REFUND_ACCOUNT).refundable());

		assertEquals(ReservationStatus.CANCELLED, reload(reservation).getStatus());
		ReservationPayment payment = Objects.requireNonNull(transactionTemplate.execute(
			tx -> entityManager.find(ReservationPayment.class, reservation.getId())));
		assertEquals("국민은행", payment.getRefundBankName());
		assertEquals("12345678901234", payment.getRefundAccountNumber());
		assertEquals("김민지", payment.getRefundAccountHolder());
		assertNull(payment.getRefundedAt());
	}

	// 입금 확인 후 환불 기한 전에는 환불 계좌 없이 취소할 수 없는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"DEPOSIT_CONFIRMED", "CONFIRMED"})
	void requiresRefundAccountBeforeDeadline(ReservationStatus status) {
		Reservation reservation = reservation(customer, status, REFUNDABLE_STARTS_AT);

		assertRefused(reservation, status, ReservationErrorCode.REFUND_ACCOUNT_REQUIRED,
			() -> service.cancel(customer.getId(), reservation.getId(), null));
	}

	// 입금 확인 전이거나 환불 기한이 지났으면 환불 계좌 없이 취소할 수 있고, 환불은 없는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class,
		names = {"REQUESTED", "DEPOSIT_PENDING", "DEPOSIT_CONFIRMED", "CONFIRMED"})
	void cancelsWithoutRefund(ReservationStatus status) {
		Reservation reservation = reservation(customer, status, NON_REFUNDABLE_STARTS_AT);

		assertFalse(service.cancel(customer.getId(), reservation.getId(), null).refundable());

		assertEquals(ReservationStatus.CANCELLED, reload(reservation).getStatus());
	}

	// 환불받을 수 없는 예약에 환불 계좌를 보내면, 환불되는 줄 알고 취소하지 않도록 거부하는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class,
		names = {"REQUESTED", "DEPOSIT_PENDING", "DEPOSIT_CONFIRMED", "CONFIRMED"})
	void refusesRefundAccountWhenNotRefundable(ReservationStatus status) {
		Reservation reservation = reservation(customer, status, NON_REFUNDABLE_STARTS_AT);

		assertRefused(reservation, status, ReservationErrorCode.NOT_REFUNDABLE,
			() -> service.cancel(customer.getId(), reservation.getId(), REFUND_ACCOUNT));
	}

	// 시술 시작 직전까지는 취소할 수 있는지 확인한다.
	@Test
	void cancelsJustBeforeServiceStarts() {
		Reservation reservation = reservation(customer, ReservationStatus.CONFIRMED, NOW.plusMinutes(1));

		service.cancel(customer.getId(), reservation.getId(), null);

		assertEquals(ReservationStatus.CANCELLED, reload(reservation).getStatus());
	}

	// 시술 시작 시각이 되면 취소할 수 없는지 확인한다.
	@Test
	void refusesCancelAfterServiceStarts() {
		Reservation reservation = reservation(customer, ReservationStatus.CONFIRMED, NOW);

		assertRefused(reservation, ReservationStatus.CONFIRMED, ReservationErrorCode.CANCEL_EXPIRED,
			() -> service.cancel(customer.getId(), reservation.getId(), null));
	}

	// 이미 끝났거나 진행 중이 아닌 예약은 취소할 수 없는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, mode = EnumSource.Mode.EXCLUDE,
		names = {"REQUESTED", "DEPOSIT_PENDING", "DEPOSIT_CONFIRMED", "CONFIRMED"})
	void refusesNonCancellableStatus(ReservationStatus status) {
		Reservation reservation = reservation(customer, status, REFUNDABLE_STARTS_AT);

		assertRefused(reservation, status, ReservationErrorCode.INVALID_STATUS,
			() -> service.cancel(customer.getId(), reservation.getId(), null));
	}

	// 다른 고객의 예약이나 없는 예약은 찾을 수 없다고 응답하는지 확인한다.
	@Test
	void refusesOthersReservation() {
		Reservation reservation = reservation(customer, ReservationStatus.CONFIRMED, REFUNDABLE_STARTS_AT);
		User other = user("이수아", AccountType.CUSTOMER);

		assertRefused(reservation, ReservationStatus.CONFIRMED, ReservationErrorCode.RESERVATION_NOT_FOUND,
			() -> service.cancel(other.getId(), reservation.getId(), null));
		CustomException exception = assertThrows(CustomException.class,
			() -> service.cancel(customer.getId(), reservation.getId() + 1000, null));
		assertEquals(ReservationErrorCode.RESERVATION_NOT_FOUND, exception.getErrorCode());
	}

	// 관리자가 취소하면 취소한 주체와 시각, 앞뒤 공백을 뺀 사유가 저장되는지 확인한다.
	// 고객과 사장님 모두에게 취소 알림을 보낸다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class,
		names = {"REQUESTED", "DEPOSIT_PENDING", "DEPOSIT_CONFIRMED", "CONFIRMED"})
	void adminCancelsReservation(ReservationStatus status) {
		Reservation reservation = reservation(customer, status, NOW.plusMinutes(1));

		service.cancelByAdmin(reservation.getId(), " 샵 사정으로 시술이 어렵습니다. ");

		Reservation cancelled = reload(reservation);
		assertEquals(ReservationStatus.CANCELLED, cancelled.getStatus());
		assertEquals(CancelledBy.ADMIN, cancelled.getCancelledBy());
		assertEquals(NOW, cancelled.getCancelledAt());
		assertEquals("샵 사정으로 시술이 어렵습니다.", cancelled.getCancelReason());
		assertEquals(List.of(
			new Sent(customer.getId(), NotificationType.RESERVATION_CANCELLED, "예약이 취소되었어요", "손샘물 12월 12일(토)"),
			new Sent(owner.getId(), NotificationType.RESERVATION_CANCELLED, "예약이 취소되었어요", "김민지 12월 12일(토)")),
			notificationsOf(reservation));
	}

	// 관리자의 취소 사유는 선택이라, 없거나 비어 있으면 저장하지 않는지 확인한다.
	@ParameterizedTest
	@NullSource
	@ValueSource(strings = " ")
	void adminCancelsWithoutReason(String reason) {
		Reservation reservation = reservation(customer, ReservationStatus.CONFIRMED, REFUNDABLE_STARTS_AT);

		service.cancelByAdmin(reservation.getId(), reason);

		assertEquals(ReservationStatus.CANCELLED, reload(reservation).getStatus());
		assertNull(reload(reservation).getCancelReason());
	}

	// 관리자도 시술이 시작됐거나 이미 끝난 예약, 없는 예약은 취소할 수 없는지 확인한다.
	@Test
	void refusesAdminCancel() {
		Reservation started = reservation(customer, ReservationStatus.CONFIRMED, NOW);
		Reservation completed = reservation(customer, ReservationStatus.COMPLETED, REFUNDABLE_STARTS_AT);

		assertRefused(started, ReservationStatus.CONFIRMED, ReservationErrorCode.CANCEL_EXPIRED,
			() -> service.cancelByAdmin(started.getId(), null));
		assertRefused(completed, ReservationStatus.COMPLETED, ReservationErrorCode.INVALID_STATUS,
			() -> service.cancelByAdmin(completed.getId(), null));
		CustomException exception = assertThrows(CustomException.class,
			() -> service.cancelByAdmin(completed.getId() + 1000, null));
		assertEquals(ReservationErrorCode.RESERVATION_NOT_FOUND, exception.getErrorCode());
	}

	/** 처리를 거부하고, 예약 상태가 바뀌지 않았으며 알림도 보내지 않았는지 확인한다. */
	private void assertRefused(Reservation reservation, ReservationStatus unchangedStatus, BaseErrorCode errorCode,
		Executable action) {
		CustomException exception = assertThrows(CustomException.class, action);
		assertEquals(errorCode, exception.getErrorCode());
		assertEquals(unchangedStatus, reload(reservation).getStatus());
		assertEquals(List.of(), notificationsOf(reservation));
	}

	/** 이 예약으로 보낸 알림을 받는 사람, 타입, 제목, 본문으로 모은다. */
	private List<Sent> notificationsOf(Reservation reservation) {
		return Objects.requireNonNull(transactionTemplate.execute(status -> entityManager.createQuery(
				"select n from Notification n where n.targetId = :id order by n.id", Notification.class)
			.setParameter("id", reservation.getId()).getResultStream()
			.map(n -> new Sent(n.getUser().getId(), n.getType(), n.getTitle(), n.getBody())).toList()));
	}

	private record Sent(Long receiverId, NotificationType type, String title, String body) {
	}

	private Reservation reload(Reservation reservation) {
		return Objects.requireNonNull(transactionTemplate.execute(
			status -> entityManager.find(Reservation.class, reservation.getId())));
	}

	private User user(String name, AccountType accountType) {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("user-" + UUID.randomUUID())
			.name(name).accountType(accountType).build());
	}

	private Reservation reservation(User reservedBy, ReservationStatus status, LocalDateTime startsAt) {
		Estimate estimate = persist(Estimate.builder().user(reservedBy).estimateImageUrl("estimates/nail.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(NOW.plusHours(24))
			.extensionRequired(false).removalType(RemovalType.NONE).customerRequest("참고사항").build());
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate).shop(shop)
			.status(EstimateResponseStatus.PROPOSED).build());
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response)
			.designer(designer).startsAt(startsAt).endsAt(startsAt.plusHours(3)).build());
		return persist(Reservation.builder().user(reservedBy).estimateSchedule(schedule).status(status)
			.startsAt(startsAt).endsAt(startsAt.plusMinutes(90)).build());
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
