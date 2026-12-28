package nailroad.domain.reservation.service;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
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
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.notification.entity.Notification;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.repository.NotificationRepository;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.request.ReservationCreateRequest;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.DesignerRepository;
import nailroad.domain.user.entity.User;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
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
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@SpringJUnitConfig(ReservationRequestPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.reservation.deposit-price=20000"
})
class ReservationRequestPersistenceTest {

	/** 테스트의 현재 시각: 2026-12-10 10:00 (한국 시간) */
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 10, 0);
	/** 사장님이 제안한 일정: 12월 12일 12:00~15:00, 시술 90분 */
	private static final LocalDateTime SCHEDULE_STARTS_AT = LocalDateTime.of(2026, 12, 12, 12, 0);
	private static final LocalDateTime SCHEDULE_ENDS_AT = LocalDateTime.of(2026, 12, 12, 15, 0);
	private static final int DURATION_MINUTES = 90;

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "reservation_request_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private ReservationService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@MockitoSpyBean
	private ReservationRepository reservations;

	private User customer;
	private User owner;
	private Shop shop;
	private Designer designer;
	private Estimate estimate;
	private EstimateResponse response;
	private EstimateSchedule schedule;

	@BeforeEach
	void setUp() {
		customer = persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("customer").name("김민지")
			.build());
		owner = user("owner");
		shop = shop(owner);
		designer = persist(Designer.builder().shop(shop).name("서연").build());
		estimate = estimate(customer);
		response = response(estimate, shop, EstimateResponseStatus.PROPOSED);
		schedule = schedule(response, SCHEDULE_STARTS_AT, SCHEDULE_ENDS_AT);
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Notification", "Reservation", "EstimateSchedule",
				"EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 제안된 일정 안에서 시작 시간을 고르면, 시작·종료 시간이 저장된 예약 대기 상태의 예약이 만들어지는지 확인한다.
	@Test
	void requestsReservationWithStartAndEndTime() {
		Long reservationId = service.request(customer.getId(), request(schedule, at("13:00"))).reservationId();

		Reservation reservation = reservation(reservationId);
		assertEquals(ReservationStatus.REQUESTED, reservation.getStatus());
		assertEquals(customer.getId(), reservation.getUser().getId());
		assertEquals(schedule.getId(), reservation.getEstimateSchedule().getId());
		assertEquals(at("13:00"), reservation.getStartsAt());
		assertEquals(at("14:30"), reservation.getEndsAt());
	}

	// 예약을 신청하면 사장님께 고객 이름과 시술 날짜를 담은 새 예약 신청 알림을 보내는지 확인한다.
	@Test
	void notifiesOwnerOfRequest() {
		Long reservationId = service.request(customer.getId(), request(schedule, at("13:00"))).reservationId();

		assertEquals(List.of(new Sent(owner.getId(), NotificationType.RESERVATION_REQUESTED, "새 예약 신청이 왔어요",
			"김민지 12월 12일(토)")), notificationsOf(reservationId));
	}

	// 카카오 닉네임이 없어 이름이 비어 있는 고객이 신청하면, 사장님 알림에는 "고객"으로 표시하는지 확인한다.
	@ParameterizedTest
	@NullSource
	@ValueSource(strings = " ")
	void notifiesOwnerWithFallbackNameWhenCustomerHasNoName(String name) {
		User nameless = persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("nameless").name(name)
			.build());
		EstimateSchedule namelessSchedule = schedule(response(estimate(nameless), shop, EstimateResponseStatus.PROPOSED),
			SCHEDULE_STARTS_AT, SCHEDULE_ENDS_AT);

		Long reservationId = service.request(nameless.getId(), request(namelessSchedule, at("13:00"))).reservationId();

		assertEquals(List.of(new Sent(owner.getId(), NotificationType.RESERVATION_REQUESTED, "새 예약 신청이 왔어요",
			"고객 12월 12일(토)")), notificationsOf(reservationId));
	}

	// 시술이 제안된 일정의 시작 시각에 시작하거나 종료 시각에 딱 맞춰 끝나는 시간은 신청할 수 있는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {"12:00", "12:30", "13:30"})
	void allowsServiceWithinProposedSchedule(String startTime) {
		Long reservationId = service.request(customer.getId(), request(schedule, at(startTime))).reservationId();

		assertEquals(at(startTime).plusMinutes(DURATION_MINUTES), reservation(reservationId).getEndsAt());
	}

	// 시술이 제안된 일정보다 일찍 시작하거나 늦게 끝나면 신청할 수 없는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {"11:30", "14:00", "14:30"})
	void rejectsServiceOutsideProposedSchedule(String startTime) {
		assertRejected(ReservationErrorCode.OUT_OF_SCHEDULE,
			() -> service.request(customer.getId(), request(schedule, at(startTime))));
	}

	// 시작 시간이 30분 단위가 아니면 신청할 수 없는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {"13:15", "13:00:30"})
	void rejectsStartTimeNotOnHalfHour(String startTime) {
		assertRejected(ReservationErrorCode.INVALID_START_TIME,
			() -> service.request(customer.getId(), request(schedule, at(startTime))));
	}

	// 당일 예약은 전화로만 받으므로, 아직 지나지 않은 시간이어도 오늘이나 지난 날짜는 신청할 수 없는지 확인한다.
	@ParameterizedTest
	@CsvSource({"0, 09:00", "0, 10:00", "0, 12:00", "-1, 12:00"})
	void rejectsTodayOrPastDate(int daysFromToday, String startTime) {
		LocalDateTime day = NOW.toLocalDate().plusDays(daysFromToday).atStartOfDay();
		EstimateSchedule daySchedule = schedule(response, day.plusHours(8), day.plusHours(20));
		LocalDateTime startsAt = LocalDateTime.of(day.toLocalDate(), LocalTime.parse(startTime));

		assertRejected(ReservationErrorCode.SAME_DAY_NOT_ALLOWED,
			() -> service.request(customer.getId(), request(daySchedule, startsAt)));
	}

	// 내일 일정이면 현재 시각보다 이른 시간대여도 신청할 수 있는지 확인한다.
	@Test
	void allowsTomorrowEvenBeforeCurrentTimeOfDay() {
		LocalDateTime tomorrow = NOW.toLocalDate().plusDays(1).atStartOfDay();
		EstimateSchedule tomorrowSchedule = schedule(response, tomorrow.plusHours(8), tomorrow.plusHours(13));

		Long reservationId = service.request(customer.getId(), request(tomorrowSchedule, tomorrow.plusHours(9)))
			.reservationId();

		assertEquals(tomorrow.plusHours(9), reservation(reservationId).getStartsAt());
	}

	// 사장님이 견적을 보낸 지 24시간이 지나면 그 견적으로는 신청할 수 없는지 확인한다.
	@ParameterizedTest
	@ValueSource(longs = {24 * 60, 24 * 60 + 1})
	void rejectsExpiredProposal(long minutesSinceProposal) {
		respondedAt(response, NOW.minusMinutes(minutesSinceProposal));

		assertRejected(ReservationErrorCode.PROPOSAL_EXPIRED,
			() -> service.request(customer.getId(), request(schedule, at("13:00"))));
	}

	// 견적을 보낸 지 24시간이 되기 직전까지는 신청할 수 있는지 확인한다.
	@Test
	void allowsProposalJustBeforeExpiry() {
		respondedAt(response, NOW.minusHours(24).plusMinutes(1));

		Long reservationId = service.request(customer.getId(), request(schedule, at("13:00"))).reservationId();

		assertEquals(at("13:00"), reservation(reservationId).getStartsAt());
	}

	// 견적을 보낸 시각이 없는 응답은 유효기간을 알 수 없어 신청할 수 없는지 확인한다.
	@Test
	void rejectsProposalWithoutRespondedAt() {
		respondedAt(response, null);

		assertRejected(ReservationErrorCode.NOT_RESERVABLE,
			() -> service.request(customer.getId(), request(schedule, at("13:00"))));
	}

	// 다른 고객의 견적 일정이거나 없는 일정이면 찾을 수 없다고 응답하는지 확인한다.
	@Test
	void rejectsScheduleOfAnotherCustomerOrMissingSchedule() {
		User another = user("another");

		assertRejected(ReservationErrorCode.SCHEDULE_NOT_FOUND,
			() -> service.request(another.getId(), request(schedule, at("13:00"))));
		assertRejected(ReservationErrorCode.SCHEDULE_NOT_FOUND,
			() -> service.request(customer.getId(), new ReservationCreateRequest(-1L, at("13:00"))));
	}

	// 탈퇴한 회원은 남아 있는 견적으로도 예약을 신청할 수 없는지 확인한다.
	@Test
	void rejectsWithdrawnCustomer() {
		transactionTemplate.executeWithoutResult(tx ->
			entityManager.find(User.class, customer.getId()).withdraw(NOW.minusMinutes(1)));

		assertRejected(AuthErrorCode.USER_NOT_FOUND,
			() -> service.request(customer.getId(), request(schedule, at("13:00"))));
	}

	// 삭제한 샵이 보낸 견적으로는 신청할 수 없는지 확인한다.
	@Test
	void rejectsProposalOfDeletedShop() {
		transactionTemplate.executeWithoutResult(tx ->
			entityManager.find(Shop.class, shop.getId()).delete(NOW.minusMinutes(1)));

		assertRejected(ReservationErrorCode.NOT_RESERVABLE,
			() -> service.request(customer.getId(), request(schedule, at("13:00"))));
	}

	// 샵을 삭제하는 중에 신청하면 삭제가 끝나기를 기다렸다가 거절해, 삭제한 샵에 예약이 남지 않는지 확인한다.
	@Test
	void waitsForShopDeletionInProgress() throws Exception {
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			Future<?> requesting = transactionTemplate.execute(tx -> {
				entityManager.find(Shop.class, shop.getId()).delete(NOW);
				entityManager.flush();
				Future<?> future = executor.submit(
					() -> service.request(customer.getId(), request(schedule, at("13:00"))));
				assertThrows(TimeoutException.class, () -> future.get(1, TimeUnit.SECONDS));
				return future;
			});

			ExecutionException exception = assertThrows(ExecutionException.class,
				() -> Objects.requireNonNull(requesting).get(5, TimeUnit.SECONDS));
			assertEquals(ReservationErrorCode.NOT_RESERVABLE,
				((CustomException) exception.getCause()).getErrorCode());
			assertEquals(0, reservations.count());
		} finally {
			executor.shutdownNow();
		}
	}

	// 사장님이 견적을 보낸 상태(PROPOSED)가 아닌 응답의 일정은 신청할 수 없는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = EstimateResponseStatus.class, names = "PROPOSED", mode = EnumSource.Mode.EXCLUDE)
	void rejectsResponseNotProposed(EstimateResponseStatus status) {
		changeStatus(response, status);

		assertRejected(ReservationErrorCode.NOT_RESERVABLE,
			() -> service.request(customer.getId(), request(schedule, at("13:00"))));
	}

	// 고객에게 진행 중인 예약이 있으면, 다른 견적으로도 새 예약을 신청할 수 없는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class,
		names = {"REQUESTED", "DEPOSIT_PENDING", "DEPOSIT_CONFIRMED", "CHANGE_REQUESTED", "CONFIRMED", "CHANGED"})
	void rejectsWhenCustomerHasActiveReservation(ReservationStatus status) {
		existingReservation(customer, otherEstimateSchedule(), status, at("12:00"));

		assertRejected(ReservationErrorCode.ACTIVE_RESERVATION_EXISTS,
			() -> service.request(customer.getId(), request(schedule, at("13:00"))));
	}

	// 이전 예약이 거절·취소되었거나 시술이 끝났으면 다른 견적으로 다시 신청할 수 있는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"REJECTED", "CANCELLED", "CANCELLED_UNPAID", "COMPLETED"})
	void allowsAfterPreviousReservationClosed(ReservationStatus status) {
		existingReservation(customer, otherEstimateSchedule(), status, at("12:00"));

		service.request(customer.getId(), request(schedule, at("13:00")));

		assertEquals(2, reservations.count());
	}

	// 확정 예약은 시술 종료 시각이 지났어도 자동 처리로 시술 완료가 되기 전까지는 진행 중으로 보는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"CONFIRMED", "CHANGED"})
	void rejectsUntilConfirmedReservationIsCompleted(ReservationStatus status) {
		existingReservation(customer, otherEstimateSchedule(), status, NOW.minusMinutes(DURATION_MINUTES));

		assertRejected(ReservationErrorCode.ACTIVE_RESERVATION_EXISTS,
			() -> service.request(customer.getId(), request(schedule, at("13:00"))));
	}

	// 다른 고객의 진행 중인 예약은 (시간이 겹치지 않으면) 신청을 막지 않는지 확인한다.
	@Test
	void ignoresActiveReservationOfAnotherCustomer() {
		existingReservation(user("another"), otherEstimateSchedule(), ReservationStatus.REQUESTED,
			at("12:00").plusDays(1));

		service.request(customer.getId(), request(schedule, at("13:00")));

		assertEquals(2, reservations.count());
	}

	// 사장님이 예약을 거절한 견적은, 같은 견적의 다른 날짜 일정으로도 다시 신청할 수 없는지 확인한다.
	@Test
	void rejectsProposalWhoseReservationWasRejected() {
		existingReservation(customer, schedule, ReservationStatus.REJECTED, at("12:00"));
		changeStatus(response, EstimateResponseStatus.DECLINED);
		EstimateSchedule nextDay = schedule(response, SCHEDULE_STARTS_AT.plusDays(1), SCHEDULE_ENDS_AT.plusDays(1));

		assertRejected(ReservationErrorCode.REJECTED_PROPOSAL,
			() -> service.request(customer.getId(), request(nextDay, at("13:00").plusDays(1))));
	}

	// 예약이 취소된 견적은 유효기간이 남아 있으면 다시 신청할 수 있는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"CANCELLED", "CANCELLED_UNPAID"})
	void allowsProposalAgainAfterCancel(ReservationStatus status) {
		existingReservation(customer, schedule, status, at("12:00"));

		service.request(customer.getId(), request(schedule, at("13:00")));

		assertEquals(2, reservations.count());
	}

	// 예약을 신청해도 고객의 다른 견적들은 사장님이 확정할 때까지 그대로 열어 두는지 확인한다.
	@Test
	void keepsOtherProposalsOpen() {
		EstimateResponse sameEstimateProposal = response(estimate, shop(user("other-owner")),
			EstimateResponseStatus.PROPOSED);
		EstimateResponse otherEstimateProposal = response(estimate(customer), shop, EstimateResponseStatus.PROPOSED);

		service.request(customer.getId(), request(schedule, at("13:00")));

		assertEquals(EstimateResponseStatus.PROPOSED, statusOf(response));
		assertEquals(EstimateResponseStatus.PROPOSED, statusOf(sameEstimateProposal));
		assertEquals(EstimateResponseStatus.PROPOSED, statusOf(otherEstimateProposal));
	}

	// 한 고객이 서로 다른 견적으로 동시에 신청해도 예약은 하나만 만들어지고, 나머지는 진행 중인 예약이 있다고 응답하는지 확인한다.
	@Test
	void createsOneReservationForConcurrentRequestsOfSameCustomer() throws Exception {
		EstimateSchedule otherSchedule = otherEstimateSchedule();
		List<Throwable> failures = requestConcurrently(
			() -> service.request(customer.getId(), request(schedule, at("12:00"))),
			() -> service.request(customer.getId(), request(otherSchedule, at("13:00").plusDays(1))),
			answer -> doAnswer(answer).when(reservations).existsByUser_IdAndStatusIn(any(), any()));

		assertEquals(1, reservations.count());
		assertEquals(1, failures.size());
		assertEquals(ReservationErrorCode.ACTIVE_RESERVATION_EXISTS,
			((CustomException) failures.get(0)).getErrorCode());
	}

	// 다른 고객이 같은 디자이너의 겹치는 시간을 잡아 두었으면 신청할 수 없는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class,
		names = {"REQUESTED", "DEPOSIT_PENDING", "DEPOSIT_CONFIRMED", "CHANGE_REQUESTED", "CONFIRMED", "CHANGED"})
	void rejectsTimeTakenForSameDesigner(ReservationStatus status) {
		User other = user("other-customer");
		existingReservation(other, otherCustomerSchedule(other, designer), status, at("12:00"));

		assertRejected(ReservationErrorCode.TIME_TAKEN,
			() -> service.request(customer.getId(), request(schedule, at("13:00"))));
	}

	// 조금이라도 겹치면 막고, 한 예약이 끝나는 시각에 다른 예약이 시작하는 것은 허용하는지 확인한다. (시술 90분)
	@ParameterizedTest
	@CsvSource({"12:00, 12:00, false", "12:00, 13:00, false", "13:00, 12:00, false",
		"12:00, 13:30, true", "13:30, 12:00, true"})
	void checksOverlapAtBoundaries(String takenStart, String requestedStart, boolean allowed) {
		User other = user("other-customer");
		existingReservation(other, otherCustomerSchedule(other, designer), ReservationStatus.CONFIRMED, at(takenStart));

		if (allowed) {
			service.request(customer.getId(), request(schedule, at(requestedStart)));
			assertEquals(2, reservations.count());
		} else {
			assertRejected(ReservationErrorCode.TIME_TAKEN,
				() -> service.request(customer.getId(), request(schedule, at(requestedStart))));
		}
	}

	// 거절·취소된 예약이 있던 시간은 다시 신청할 수 있는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"REJECTED", "CANCELLED", "CANCELLED_UNPAID"})
	void allowsTimeReleasedByClosedReservation(ReservationStatus status) {
		User other = user("other-customer");
		existingReservation(other, otherCustomerSchedule(other, designer), status, at("13:00"));

		service.request(customer.getId(), request(schedule, at("13:00")));

		assertEquals(2, reservations.count());
	}

	// 같은 시간이어도 다른 디자이너의 예약이면 신청할 수 있는지 확인한다.
	@Test
	void allowsSameTimeWithAnotherDesigner() {
		User other = user("other-customer");
		Designer anotherDesigner = persist(Designer.builder().shop(shop).name("민지").build());
		existingReservation(other, otherCustomerSchedule(other, anotherDesigner), ReservationStatus.CONFIRMED,
			at("13:00"));

		service.request(customer.getId(), request(schedule, at("13:00")));

		assertEquals(2, reservations.count());
	}

	// 서로 다른 고객이 같은 디자이너의 같은 시간에 동시에 신청해도 예약은 하나만 만들어지는지 확인한다.
	@Test
	void createsOneReservationForConcurrentRequestsOfSameDesignerTime() throws Exception {
		User other = user("other-customer");
		EstimateSchedule otherSchedule = otherCustomerSchedule(other, designer);
		List<Throwable> failures = requestConcurrently(
			() -> service.request(customer.getId(), request(schedule, at("13:00"))),
			() -> service.request(other.getId(), request(otherSchedule, at("13:00"))),
			answer -> doAnswer(answer).when(reservations)
				.existsOverlappingByDesignerId(any(), any(), any(), any()));

		assertEquals(1, reservations.count());
		assertEquals(1, failures.size());
		assertEquals(ReservationErrorCode.TIME_TAKEN, ((CustomException) failures.get(0)).getErrorCode());
	}

	/**
	 * 두 신청을 동시에 보내고 실패한 쪽의 예외를 돌려준다.
	 * 첫 신청은 중복 확인(stubCheck로 지정한 저장소 메서드)에서 두 번째 신청이 같은 확인에 도착하기를 최대 1초 기다린다.
	 * 신청이 직렬화되지 않으면 두 신청이 모두 "겹치는 예약 없음"을 보고 각각 저장한다.
	 */
	private List<Throwable> requestConcurrently(Runnable firstRequest, Runnable secondRequest,
		Consumer<Answer<?>> stubCheck) throws InterruptedException {
		CountDownLatch firstChecking = new CountDownLatch(1);
		CountDownLatch secondChecking = new CountDownLatch(1);
		AtomicInteger checks = new AtomicInteger();
		Answer<?> realRepository = mockingDetails(reservations).getMockCreationSettings().getDefaultAnswer();
		stubCheck.accept(invocation -> {
			if (checks.incrementAndGet() == 1) {
				firstChecking.countDown();
				secondChecking.await(1, TimeUnit.SECONDS);
			} else {
				secondChecking.countDown();
			}
			return realRepository.answer(invocation);
		});
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<?> first = executor.submit(firstRequest);
			assertTrue(firstChecking.await(5, TimeUnit.SECONDS));
			Future<?> second = executor.submit(secondRequest);
			return Stream.of(first, second).map(future -> {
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
	}

	/** 신청이 거절되면 예약이 새로 저장되지 않는지도 함께 확인한다. */
	private void assertRejected(BaseErrorCode errorCode, Executable request) {
		long reservationCount = reservations.count();
		long notificationCount = notificationCount();

		CustomException exception = assertThrows(CustomException.class, request);

		assertEquals(errorCode, exception.getErrorCode());
		assertEquals(reservationCount, reservations.count());
		assertEquals(notificationCount, notificationCount());
	}

	private long notificationCount() {
		return Objects.requireNonNull(transactionTemplate.execute(status -> entityManager
			.createQuery("select count(n) from Notification n", Long.class).getSingleResult()));
	}

	private static LocalDateTime at(String time) {
		return LocalDateTime.of(SCHEDULE_STARTS_AT.toLocalDate(), LocalTime.parse(time));
	}

	private static ReservationCreateRequest request(EstimateSchedule schedule, LocalDateTime startsAt) {
		return new ReservationCreateRequest(schedule.getId(), startsAt);
	}

	private Reservation reservation(Long id) {
		return transactionTemplate.execute(status -> entityManager.createQuery("""
				select r from Reservation r join fetch r.user join fetch r.estimateSchedule where r.id = :id
				""", Reservation.class).setParameter("id", id).getSingleResult());
	}

	private EstimateResponseStatus statusOf(EstimateResponse response) {
		return transactionTemplate.execute(status ->
			entityManager.find(EstimateResponse.class, response.getId()).getStatus());
	}

	private void changeStatus(EstimateResponse response, EstimateResponseStatus status) {
		transactionTemplate.executeWithoutResult(tx -> entityManager
			.createQuery("update EstimateResponse r set r.status = :status where r.id = :id")
			.setParameter("status", status).setParameter("id", response.getId()).executeUpdate());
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

	private <T> T persist(T entity) {
		transactionTemplate.executeWithoutResult(status -> entityManager.persist(entity));
		return entity;
	}

	private User user(String providerId) {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId(providerId).build());
	}

	private Shop shop(User owner) {
		return persist(Shop.builder().user(owner).shopName("손샘물").shopAddress("서울특별시 마포구 양화로 123")
			.approvalStatus(ShopApprovalStatus.APPROVED).build());
	}

	private Estimate estimate(User customer) {
		return persist(Estimate.builder().user(customer).estimateImageUrl("estimates/1/nail.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(NOW.plusHours(24)).build());
	}

	/** 견적 응답 작성 API가 아직 없어 상태, 소요 시간, 견적을 보낸 시각(1시간 전)은 쿼리로 넣는다. */
	private EstimateResponse response(Estimate estimate, Shop shop, EstimateResponseStatus status) {
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate).shop(shop)
			.status(EstimateResponseStatus.PENDING).build());
		transactionTemplate.executeWithoutResult(tx -> entityManager.createQuery("""
				update EstimateResponse r
				set r.status = :status, r.durationTimes = :duration, r.respondedAt = :respondedAt
				where r.id = :id
				""").setParameter("status", status).setParameter("duration", DURATION_MINUTES)
			.setParameter("respondedAt", NOW.minusHours(1)).setParameter("id", response.getId()).executeUpdate());
		return response;
	}

	private void respondedAt(EstimateResponse response, LocalDateTime respondedAt) {
		transactionTemplate.executeWithoutResult(tx -> entityManager
			.createQuery("update EstimateResponse r set r.respondedAt = :respondedAt where r.id = :id")
			.setParameter("respondedAt", respondedAt).setParameter("id", response.getId()).executeUpdate());
	}

	/** 같은 고객의 다른 견적 요청에 다른 샵이 보낸 일정(12월 13일 12:00~15:00) */
	/** 다른 고객의 견적 요청에 같은 샵이 주어진 디자이너로 보낸 일정(12월 12일 12:00~15:00) */
	private EstimateSchedule otherCustomerSchedule(User otherCustomer, Designer scheduleDesigner) {
		EstimateResponse otherResponse = response(estimate(otherCustomer), shop, EstimateResponseStatus.PROPOSED);
		return persist(EstimateSchedule.builder().estimateResponse(otherResponse).designer(scheduleDesigner)
			.startsAt(SCHEDULE_STARTS_AT).endsAt(SCHEDULE_ENDS_AT).build());
	}

	private EstimateSchedule otherEstimateSchedule() {
		EstimateResponse otherResponse = response(estimate(customer), shop(user("other-estimate-owner")),
			EstimateResponseStatus.PROPOSED);
		return schedule(otherResponse, SCHEDULE_STARTS_AT.plusDays(1), SCHEDULE_ENDS_AT.plusDays(1));
	}

	private Reservation existingReservation(User owner, EstimateSchedule schedule, ReservationStatus status,
		LocalDateTime startsAt) {
		return persist(Reservation.builder().user(owner).estimateSchedule(schedule).status(status)
			.startsAt(startsAt).endsAt(startsAt.plusMinutes(DURATION_MINUTES)).build());
	}

	private EstimateSchedule schedule(EstimateResponse response, LocalDateTime startsAt, LocalDateTime endsAt) {
		return persist(EstimateSchedule.builder().estimateResponse(response).designer(designer)
			.startsAt(startsAt).endsAt(endsAt).build());
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {Notification.class, Reservation.class, Estimate.class, Shop.class, User.class, Design.class})
	@EnableJpaRepositories(basePackageClasses = {NotificationRepository.class, ReservationRepository.class, EstimateScheduleRepository.class,
		DesignerRepository.class,
		UserRepository.class})
	@Import({NotificationService.class, ReservationService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		Clock clock() {
			return Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
		}
	}
}
