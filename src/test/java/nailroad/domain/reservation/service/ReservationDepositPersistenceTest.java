package nailroad.domain.reservation.service;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.DepositItem;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.RefundItem;
import nailroad.domain.admin.service.AdminReservationService;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.notification.entity.Notification;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.repository.NotificationRepository;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.reservation.code.ReservationErrorCode;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 관리자의 예약금 입금 확인과 예약금 목록, 환불 목록과 환불 완료, 사장님의 최종 확정을 확인한다. */
@SpringJUnitConfig(ReservationDepositPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.reservation.deposit-price=20000"
})
class ReservationDepositPersistenceTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 14, 0);
	/** 시술은 내일 같은 시각에 시작한다. */
	private static final LocalDateTime STARTS_AT = NOW.plusDays(1);

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "reservation_deposit_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private ReservationService service;
	@Autowired
	private AdminReservationService adminService;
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
		shop = shop(owner, "손샘물");
		designer = persist(Designer.builder().shop(shop).name("수연").build());
		customer = persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("user-" + UUID.randomUUID())
			.name("김민지").phone("010-1234-5678").accountType(AccountType.CUSTOMER).build());
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Notification", "ReservationPayment", "Reservation",
				"EstimateSchedule", "EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 입금을 확인하면 송금 완료가 되고, 입금 확인 시각과 함께 수수료 100원을 뺀 송금 기록이 저장되며, 고객과 사장님 모두에게 알리는지 확인한다.
	@Test
	void confirmsDeposit() {
		Reservation reservation = reservation(shop, designer, ReservationStatus.DEPOSIT_PENDING, STARTS_AT);
		payment(reservation, NOW.plusHours(1));

		service.confirmDeposit(reservation.getId());

		assertEquals(ReservationStatus.DEPOSIT_CONFIRMED, reload(reservation).getStatus());
		ReservationPayment payment = reloadPayment(reservation);
		assertEquals(NOW, payment.getDepositVerifiedAt());
		assertEquals(100, payment.getFeePrice());
		assertEquals(19_900, payment.getPaymentPrice());
		assertEquals(NOW, payment.getPaidAt());
		assertEquals(List.of(
			new Sent(customer.getId(), NotificationType.RESERVATION_DEPOSIT_CONFIRMED, "예약금 입금이 확인됐어요",
				"손샘물 12월 13일(일)"),
			new Sent(owner.getId(), NotificationType.RESERVATION_DEPOSIT_CONFIRMED, "예약금 입금을 확인해 주세요",
				"김민지 12월 13일(일)")), notificationsOf(reservation.getId()));
	}

	// 초기 입점샵은 수수료 없이 예약금 20,000원을 그대로 송금한 것으로 기록하는지 확인한다.
	@Test
	void confirmsDepositWithoutFeeForEarlyPartner() {
		markEarlyPartner(shop);
		Reservation reservation = reservation(shop, designer, ReservationStatus.DEPOSIT_PENDING, STARTS_AT);
		payment(reservation, NOW.plusHours(1));

		service.confirmDeposit(reservation.getId());

		assertEquals(0, reloadPayment(reservation).getFeePrice());
		assertEquals(20_000, reloadPayment(reservation).getPaymentPrice());
	}

	// 입금 대기가 아닌 예약은 입금을 확인할 수 없는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = "DEPOSIT_PENDING", mode = EnumSource.Mode.EXCLUDE)
	void refusesToConfirmDepositUnlessPending(ReservationStatus status) {
		Reservation reservation = reservation(shop, designer, status, STARTS_AT);

		assertRefused(reservation, status, ReservationErrorCode.INVALID_STATUS,
			() -> service.confirmDeposit(reservation.getId()));
	}

	// 입금 기한이 되는 순간부터는 자동 취소 전이라도 입금을 확인할 수 없고, 입금 확인 시각도 남지 않는지 확인한다.
	@Test
	void refusesToConfirmDepositAfterDueTime() {
		Reservation reservation = reservation(shop, designer, ReservationStatus.DEPOSIT_PENDING, STARTS_AT);
		payment(reservation, NOW);

		assertRefused(reservation, ReservationStatus.DEPOSIT_PENDING, ReservationErrorCode.DEPOSIT_EXPIRED,
			() -> service.confirmDeposit(reservation.getId()));
		assertNull(reloadPayment(reservation).getDepositVerifiedAt());
		assertNull(reloadPayment(reservation).getPaidAt());
	}

	// 없는 예약은 찾을 수 없다고 응답하는지 확인한다.
	@Test
	void refusesToConfirmDepositOfUnknownReservation() {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.confirmDeposit(Long.MAX_VALUE));
		assertEquals(ReservationErrorCode.RESERVATION_NOT_FOUND, exception.getErrorCode());
	}

	// 예약금 목록은 입금 대기를 입금 기한이 가까운 순으로 먼저, 그 뒤에 확인 완료를 최근 송금순으로 보여주는지 확인한다.
	// 입금 대기는 송금할 금액(수수료를 뺀 정산액)을, 확인 완료는 저장된 송금 기록을 보여준다.
	@Test
	void listsPendingDepositsThenCompletedOnes() {
		User otherOwner = user("다른 사장님", AccountType.SHOP_OWNER);
		Shop otherShop = shop(otherOwner, "봄네일");
		markEarlyPartner(otherShop);
		Designer otherDesigner = persist(Designer.builder().shop(otherShop).name("하늘").build());
		Reservation later = reservation(shop, designer, ReservationStatus.DEPOSIT_PENDING, STARTS_AT);
		payment(later, NOW.plusHours(2));
		Reservation sooner = reservation(otherShop, otherDesigner, ReservationStatus.DEPOSIT_PENDING,
			STARTS_AT.plusHours(3));
		payment(sooner, NOW.plusMinutes(30));
		Reservation olderPaid = completed(100, NOW.minusDays(2));
		// 초기 입점샵이던 때 수수료 없이 송금했다면, 지금 수수료 기준과 달라도 기록된 금액을 보여준다.
		Reservation newerPaid = completed(0, NOW.minusDays(1));
		reservation(shop, designer, ReservationStatus.REQUESTED, STARTS_AT);

		List<DepositItem> items = adminService.getDepositList();

		assertEquals(List.of(sooner.getId(), later.getId(), newerPaid.getId(), olderPaid.getId()),
			items.stream().map(DepositItem::reservationId).toList());
		DepositItem first = items.getFirst();
		assertEquals("김민지", first.customerName());
		assertEquals("봄네일", first.shopName());
		assertEquals(true, first.earlyPartner());
		assertEquals("봄네일은행", first.bankName());
		assertEquals("12345678901234", first.accountNumber());
		assertEquals("봄네일 사장님", first.accountHolder());
		assertEquals(STARTS_AT.plusHours(3), first.startsAt());
		assertEquals(20_000, first.depositPrice());
		assertEquals(NOW.plusMinutes(30), first.depositDueAt());
		assertEquals(0, first.feePrice());
		assertEquals(20_000, first.paymentPrice());
		assertNull(first.paidAt());
		assertEquals(100, items.get(1).feePrice());
		assertEquals(19_900, items.get(1).paymentPrice());
		DepositItem newerCompleted = items.get(2);
		assertEquals(false, newerCompleted.earlyPartner());
		assertEquals(0, newerCompleted.feePrice());
		assertEquals(20_000, newerCompleted.paymentPrice());
		assertEquals(NOW.minusDays(1), newerCompleted.paidAt());
		assertEquals(100, items.get(3).feePrice());
	}

	/** 입금 확인과 송금이 끝난 예약을 만든다. */
	private Reservation completed(int feePrice, LocalDateTime paidAt) {
		Reservation reservation = reservation(shop, designer, ReservationStatus.DEPOSIT_CONFIRMED, STARTS_AT);
		ReservationPayment payment = ReservationPayment.builder().reservation(reservation).depositPrice(20_000)
			.depositDueAt(paidAt.plusHours(1)).build();
		payment.verifyDeposit(feePrice, paidAt);
		persist(payment);
		return reservation;
	}

	// 환불 목록은 환불 대기(먼저 취소한 순), 입금 확인 필요(최근 30일, 최근 취소순), 환불 완료(최근 환불순) 순으로 보여주는지 확인한다.
	// 환불 기한이 지나 취소했거나 취소되지 않은 예약은 보여주지 않는다.
	@Test
	void listsPendingThenUnverifiedThenCompletedRefunds() {
		ReservationPayment refundedFirst = cancelled(CancelledBy.CUSTOMER, true, true, NOW.minusDays(5));
		ReservationPayment refundedLast = cancelled(CancelledBy.ADMIN, true, false, NOW.minusDays(6));
		refunded(refundedFirst, NOW.minusDays(2));
		refunded(refundedLast, NOW.minusDays(1));
		ReservationPayment byCustomer = cancelled(CancelledBy.CUSTOMER, true, true, NOW.minusHours(1));
		ReservationPayment byAdmin = cancelled(CancelledBy.ADMIN, true, false, NOW.minusHours(3));
		ReservationPayment bySystem = cancelled(CancelledBy.SYSTEM, true, false, NOW.minusHours(4));
		cancelled(CancelledBy.CUSTOMER, true, false, NOW.minusHours(5));
		ReservationPayment unpaid = cancelled(CancelledBy.SYSTEM, false, false, NOW.minusDays(30));
		ReservationPayment unverified = cancelled(CancelledBy.CUSTOMER, false, false, NOW.minusHours(6));
		cancelled(CancelledBy.CUSTOMER, false, false, NOW.minusDays(30).minusSeconds(1));
		completed(100, NOW.minusDays(1));
		payment(reservation(shop, designer, ReservationStatus.DEPOSIT_PENDING, STARTS_AT), NOW.plusHours(1));

		List<RefundItem> items = adminService.getRefundList();

		assertEquals(Stream.of(bySystem, byAdmin, byCustomer, unverified, unpaid, refundedLast, refundedFirst)
			.map(ReservationPayment::getId).toList(), items.stream().map(RefundItem::reservationId).toList());
		assertEquals(new RefundItem(byCustomer.getId(), "김민지", "010-1234-5678", "손샘물", true, STARTS_AT,
			NOW.minusHours(1), "고객 개인 사정", "시술 2일 전까지 취소", true, 20_000, 20_000, "국민은행",
			"12345678901234", "김민지", null), items.get(2));
		assertEquals(new RefundItem(byAdmin.getId(), "김민지", "010-1234-5678", "손샘물", true, STARTS_AT,
			NOW.minusHours(3), "샵 사정으로 시술이 어렵습니다.", "전액 환불", true, 20_000, 20_000, null, null, null, null),
			items.get(1));
		assertEquals("입금 확인 전 취소", items.get(3).refundBasis());
		assertEquals(false, items.get(3).depositVerified());
		assertEquals(NOW.minusDays(1), items.get(5).refundedAt());
	}

	// 환불 완료를 누르면 환불 시각을 저장하면서 환불 계좌를 지우고, 같은 예약을 두 번 환불할 수 없으며, 고객에게 한 번만 알리는지 확인한다.
	@Test
	void completesRefundOnce() {
		Long reservationId = cancelled(CancelledBy.CUSTOMER, true, true, NOW.minusHours(1)).getId();

		service.completeRefund(reservationId);

		RefundItem refunded = adminService.getRefundList().getFirst();
		assertEquals(NOW, refunded.refundedAt());
		assertNull(refunded.bankName());
		assertNull(refunded.accountNumber());
		assertNull(refunded.accountHolder());
		assertRefundRefused(reservationId, ReservationErrorCode.NOT_REFUNDABLE);
		assertEquals(List.of(new Sent(customer.getId(), NotificationType.REFUND_COMPLETED, "예약금 환불이 완료됐어요",
			"손샘물 12월 13일(일)")), notificationsOf(reservationId));
	}

	// 입금 대기 중 취소된 예약도 입금 내역이 있으면 환불 완료로 바꿀 수 있는지 확인한다.
	@Test
	void completesRefundOfUnverifiedDeposit() {
		Long reservationId = cancelled(CancelledBy.SYSTEM, false, false, NOW.minusHours(1)).getId();

		service.completeRefund(reservationId);

		assertEquals(NOW, adminService.getRefundList().getFirst().refundedAt());
		assertRefundRefused(reservationId, ReservationErrorCode.NOT_REFUNDABLE);
	}

	// 환불 대상이 아니거나 없는 예약은 환불 완료로 바꿀 수 없는지 확인한다.
	@Test
	void refusesToCompleteRefundUnlessRefundable() {
		Reservation pending = reservation(shop, designer, ReservationStatus.DEPOSIT_PENDING, STARTS_AT);
		payment(pending, NOW.plusHours(1));
		assertRefundRefused(pending.getId(), ReservationErrorCode.NOT_REFUNDABLE);
		assertRefundRefused(completed(100, NOW).getId(), ReservationErrorCode.NOT_REFUNDABLE);
		assertRefundRefused(cancelled(CancelledBy.CUSTOMER, true, false, NOW).getId(),
			ReservationErrorCode.NOT_REFUNDABLE);
		assertRefundRefused(Long.MAX_VALUE, ReservationErrorCode.RESERVATION_NOT_FOUND);
	}

	private void assertRefundRefused(Long reservationId, ReservationErrorCode errorCode) {
		CustomException exception = assertThrows(CustomException.class, () -> service.completeRefund(reservationId));
		assertEquals(errorCode, exception.getErrorCode());
	}

	/** 취소된 예약의 예약금 정보를 만든다. 입금이 확인된 예약은 사장님이 확정까지 한 것으로 본다. */
	private ReservationPayment cancelled(CancelledBy cancelledBy, boolean depositVerified, boolean withRefundAccount,
		LocalDateTime cancelledAt) {
		Reservation reservation = reservation(shop, designer, ReservationStatus.REQUESTED, STARTS_AT);
		return transactionTemplate.execute(status -> {
			Reservation managed = entityManager.find(Reservation.class, reservation.getId());
			ReservationPayment payment = ReservationPayment.builder().reservation(managed).depositPrice(20_000)
				.depositDueAt(NOW).build();
			if (depositVerified) {
				payment.verifyDeposit(100, cancelledAt.minusDays(1));
				managed.confirm(cancelledAt.minusHours(1));
			}
			if (withRefundAccount) {
				payment.registerRefundAccount("국민은행", "12345678901234", "김민지");
			}
			managed.cancel(ReservationStatus.CANCELLED, cancelledBy,
				cancelledBy == CancelledBy.CUSTOMER ? null : "샵 사정으로 시술이 어렵습니다.", cancelledAt);
			entityManager.persist(payment);
			return payment;
		});
	}

	private void refunded(ReservationPayment payment, LocalDateTime refundedAt) {
		transactionTemplate.executeWithoutResult(status -> entityManager
			.find(ReservationPayment.class, payment.getId()).completeRefund(refundedAt));
	}

	// 사장님이 확정하면 예약 확정이 되고 확정 시각이 저장되는지 확인한다.
	@Test
	void confirmsDepositConfirmedReservation() {
		Reservation reservation = reservation(shop, designer, ReservationStatus.DEPOSIT_CONFIRMED, STARTS_AT);

		service.confirm(owner.getId(), reservation.getId());

		Reservation confirmed = reload(reservation);
		assertEquals(ReservationStatus.CONFIRMED, confirmed.getStatus());
		assertEquals(NOW, confirmed.getConfirmedAt());
		assertEquals(List.of(new Sent(customer.getId(), NotificationType.RESERVATION_CONFIRMED, "예약이 확정되었어요!",
			"손샘물 12월 13일(일)")), notificationsOf(reservation.getId()));
	}

	// 확정하면 같은 고객의 다른 대기·제안 견적만 닫고, 예약한 견적과 이미 끝난 견적, 다른 고객의 견적은 그대로 두는지 확인한다.
	@Test
	void closesCustomersOtherOpenEstimatesOnConfirm() {
		Reservation reservation = reservation(shop, designer, ReservationStatus.DEPOSIT_CONFIRMED, STARTS_AT);
		EstimateResponse reserved = reservation.getEstimateSchedule().getEstimateResponse();
		EstimateResponse pending = estimateResponse(customer, EstimateResponseStatus.PENDING);
		EstimateResponse proposed = estimateResponse(customer, EstimateResponseStatus.PROPOSED);
		EstimateResponse declined = estimateResponse(customer, EstimateResponseStatus.DECLINED);
		EstimateResponse othersProposal = estimateResponse(user("박서연", AccountType.CUSTOMER),
			EstimateResponseStatus.PROPOSED);

		service.confirm(owner.getId(), reservation.getId());

		assertEquals(EstimateResponseStatus.PROPOSED, statusOf(reserved));
		assertEquals(EstimateResponseStatus.AUTO_CLOSED, statusOf(pending));
		assertEquals(EstimateResponseStatus.AUTO_CLOSED, statusOf(proposed));
		assertEquals(EstimateResponseStatus.DECLINED, statusOf(declined));
		assertEquals(EstimateResponseStatus.PROPOSED, statusOf(othersProposal));
	}

	// 송금 완료가 아닌 예약은 확정할 수 없고, 다른 견적도 닫지 않는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = "DEPOSIT_CONFIRMED", mode = EnumSource.Mode.EXCLUDE)
	void refusesToConfirmUnlessDepositConfirmed(ReservationStatus status) {
		Reservation reservation = reservation(shop, designer, status, STARTS_AT);
		EstimateResponse pending = estimateResponse(customer, EstimateResponseStatus.PENDING);

		assertRefused(reservation, status, ReservationErrorCode.INVALID_STATUS,
			() -> service.confirm(owner.getId(), reservation.getId()));
		assertEquals(EstimateResponseStatus.PENDING, statusOf(pending));
	}

	// 시술 시작 시각이 되면 확정할 수 없는지 확인한다.
	@Test
	void refusesToConfirmOnceServiceStarts() {
		Reservation reservation = reservation(shop, designer, ReservationStatus.DEPOSIT_CONFIRMED, NOW);

		assertRefused(reservation, ReservationStatus.DEPOSIT_CONFIRMED, ReservationErrorCode.CONFIRM_EXPIRED,
			() -> service.confirm(owner.getId(), reservation.getId()));
	}

	// 시술 시작 직전에는 확정할 수 있는지 확인한다.
	@Test
	void confirmsJustBeforeServiceStarts() {
		Reservation reservation = reservation(shop, designer, ReservationStatus.DEPOSIT_CONFIRMED,
			NOW.plusMinutes(30));

		service.confirm(owner.getId(), reservation.getId());

		assertEquals(ReservationStatus.CONFIRMED, reload(reservation).getStatus());
	}

	// 다른 샵의 예약은 찾을 수 없다고 응답하는지 확인한다.
	@Test
	void refusesToConfirmReservationOfOtherShop() {
		User otherOwner = user("다른 사장님", AccountType.SHOP_OWNER);
		Reservation reservation = reservation(shop, designer, ReservationStatus.DEPOSIT_CONFIRMED, STARTS_AT);

		assertRefused(reservation, ReservationStatus.DEPOSIT_CONFIRMED, ReservationErrorCode.RESERVATION_NOT_FOUND,
			() -> service.confirm(otherOwner.getId(), reservation.getId()));
	}

	/** 처리를 거부하고, 예약 상태가 바뀌지 않았는지 확인한다. */
	private void assertRefused(Reservation reservation, ReservationStatus unchangedStatus, BaseErrorCode errorCode,
		Executable action) {
		CustomException exception = assertThrows(CustomException.class, action);
		assertEquals(errorCode, exception.getErrorCode());
		assertEquals(unchangedStatus, reload(reservation).getStatus());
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

	private ReservationPayment reloadPayment(Reservation reservation) {
		return Objects.requireNonNull(transactionTemplate.execute(
			status -> entityManager.find(ReservationPayment.class, reservation.getId())));
	}

	private EstimateResponseStatus statusOf(EstimateResponse response) {
		return Objects.requireNonNull(transactionTemplate.execute(
			status -> entityManager.find(EstimateResponse.class, response.getId()).getStatus()));
	}

	private User user(String name, AccountType accountType) {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("user-" + UUID.randomUUID())
			.name(name).accountType(accountType).build());
	}

	private Shop shop(User shopOwner, String name) {
		return persist(Shop.builder().user(shopOwner).shopName(name).shopAddress("서울특별시 서대문구 이대로 21")
			.bankName(name + "은행").accountNumber("12345678901234").accountHolder(name + " 사장님")
			.approvalStatus(ShopApprovalStatus.APPROVED).build());
	}

	private void markEarlyPartner(Shop target) {
		transactionTemplate.executeWithoutResult(status -> entityManager
			.createQuery("update Shop s set s.earlyPartner = true where s.id = :id")
			.setParameter("id", target.getId()).executeUpdate());
	}

	/** 고객의 견적 요청과, 그 요청에 해당 상태로 응답한 다른 샵의 견적 응답을 만든다. */
	private EstimateResponse estimateResponse(User estimateOwner, EstimateResponseStatus status) {
		Shop otherShop = shop(user("응답 사장님", AccountType.SHOP_OWNER), "응답샵");
		return persist(EstimateResponse.builder().estimate(estimate(estimateOwner)).shop(otherShop).status(status)
			.build());
	}

	private Estimate estimate(User estimateOwner) {
		return persist(Estimate.builder().user(estimateOwner).estimateImageUrl("estimates/nail.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(NOW.plusHours(24))
			.extensionRequired(false).removalType(RemovalType.NONE).customerRequest("참고사항").build());
	}

	private Reservation reservation(Shop reservedShop, Designer reservedDesigner, ReservationStatus status,
		LocalDateTime startsAt) {
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate(customer))
			.shop(reservedShop).status(EstimateResponseStatus.PROPOSED).build());
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response)
			.designer(reservedDesigner).startsAt(startsAt).endsAt(startsAt.plusHours(3)).build());
		return persist(Reservation.builder().user(customer).estimateSchedule(schedule).status(status)
			.startsAt(startsAt).endsAt(startsAt.plusMinutes(90)).build());
	}

	private void payment(Reservation reservation, LocalDateTime depositDueAt) {
		persist(ReservationPayment.builder().reservation(reservation).depositPrice(20_000).depositDueAt(depositDueAt)
			.build());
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
	@Import({NotificationService.class, ReservationService.class, AdminReservationService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		Clock clock() {
			return Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
		}

		@Bean
		CloudFrontImageUrlService cloudFrontImageUrlService() {
			return new CloudFrontImageUrlService("https://cdn.example.com");
		}
	}
}
