package nailroad.domain.user.service;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.entity.RefreshToken;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.auth.repository.RefreshTokenRepository;
import nailroad.domain.auth.service.KakaoUserService;
import nailroad.domain.auth.service.RefreshTokenService;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignLike;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.notification.entity.FcmToken;
import nailroad.domain.notification.entity.Notification;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.repository.FcmTokenRepository;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.ShopLike;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.code.UserErrorCode;
import nailroad.domain.user.entity.PhoneVerification;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.PhoneVerificationRepository;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(UserWithdrawalPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class UserWithdrawalPersistenceTest {

	private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000);

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "user_withdrawal_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private UserWithdrawalService service;
	@Autowired
	private RefreshTokenService refreshTokenService;
	@Autowired
	private KakaoUserService kakaoUserService;
	@Autowired
	private UserRepository users;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	// 탈퇴하면 개인정보를 지우고 토큰·알림·찜·휴대전화 인증 등 본인 데이터를 삭제하는지 확인한다.
	@Test
	void withdrawsUserAndDeletesOwnData() {
		User customer = User.builder().authProvider(AuthProvider.KAKAO)
			.providerUserId(String.valueOf(KAKAO_IDS.incrementAndGet())).name("김네일").phone("01011112222")
			.email("nail@example.com").longitude(new BigDecimal("126.9780000")).latitude(new BigDecimal("37.5665000"))
			.pushEnabled(true).build();
		customer.changePreferredTagNames(List.of("SOFT_NAIL"));
		persist(customer);
		Shop shop = shop(user(null), ShopApprovalStatus.APPROVED);
		Design design = persist(Design.builder().shop(shop).name("봄 네일").build());
		refreshTokenService.issue(customer);
		persist(new FcmToken(customer, "fcm-" + customer.getId()));
		persist(new Notification(customer, "제목", "본문", NotificationType.ESTIMATE_PROPOSED, 1L));
		persist(ShopLike.builder().user(customer).shop(shop).build());
		persist(DesignLike.builder().user(customer).design(design).build());
		persist(new PhoneVerification(customer, "01011112222", "hash", Instant.now(), Instant.now().plusSeconds(180)));

		service.withdraw(customer.getId());

		User withdrawn = users.findById(customer.getId()).orElseThrow();
		assertNotNull(withdrawn.getDeletedAt());
		assertEquals("withdrawn:" + customer.getId(), withdrawn.getProviderUserId());
		assertNull(withdrawn.getName());
		assertNull(withdrawn.getPhone());
		assertNull(withdrawn.getEmail());
		assertNull(withdrawn.getLongitude());
		assertNull(withdrawn.getLatitude());
		assertNull(withdrawn.getPreferredTagNames());
		assertFalse(withdrawn.isPushEnabled());
		for (Class<?> owned : List.of(RefreshToken.class, FcmToken.class, Notification.class, ShopLike.class,
				DesignLike.class, PhoneVerification.class)) {
			assertEquals(0, countOwnedBy(owned, customer), owned.getSimpleName());
		}
	}

	// 탈퇴 전에 발급된 리프레시 토큰으로는 액세스 토큰을 재발급받을 수 없는지 확인한다.
	@Test
	void rejectsRefreshTokenIssuedBeforeWithdrawal() {
		User customer = user(null);
		String refreshToken = refreshTokenService.issue(customer);

		service.withdraw(customer.getId());

		AuthException exception = assertThrows(AuthException.class, () -> refreshTokenService.rotate(refreshToken));
		assertEquals(AuthErrorCode.INVALID_REFRESH_TOKEN, exception.getErrorCode());
	}

	// 탈퇴한 카카오 계정으로 다시 로그인하면 새 계정으로 가입되고, 같은 전화번호도 다시 쓸 수 있는지 확인한다.
	@Test
	void sameKakaoAccountSignsUpAsNewUser() {
		User customer = user("01033334444");
		long kakaoId = Long.parseLong(customer.getProviderUserId());

		service.withdraw(customer.getId());
		User rejoined = kakaoUserService.findOrCreate(new DefaultOAuth2User(List.of(), Map.of("id", kakaoId), "id"));

		assertNotEquals(customer.getId(), rejoined.getId());
		assertNull(rejoined.getDeletedAt());
		assertFalse(users.existsByPhoneAndIdNot("01033334444", rejoined.getId()));
	}

	// 신청·입금 등 진행 중인 예약이 있으면 탈퇴를 막고 아무것도 바꾸지 않는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class,
		names = {"REQUESTED", "DEPOSIT_PENDING", "DEPOSIT_CONFIRMED", "CHANGE_REQUESTED"})
	void blocksWithdrawalWithReservationInProgress(ReservationStatus status) {
		User customer = user(null);
		reservation(customer, status, LocalDateTime.now().minusDays(1));

		assertBlocked(customer, UserErrorCode.ACTIVE_RESERVATION_EXISTS);
	}

	// 확정(또는 변경 완료)됐지만 방문이 끝나지 않은 예약이 있으면 탈퇴를 막는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"CONFIRMED", "CHANGED"})
	void blocksWithdrawalWithUpcomingVisit(ReservationStatus status) {
		User customer = user(null);
		reservation(customer, status, LocalDateTime.now().plusDays(1));

		assertBlocked(customer, UserErrorCode.ACTIVE_RESERVATION_EXISTS);
	}

	// 시술이 끝났거나 취소·거절된 예약만 있으면 탈퇴할 수 있고, 예약 이력은 남는지 확인한다.
	@Test
	void allowsWithdrawalWithOnlyFinishedReservations() {
		User customer = user(null);
		LocalDateTime lastWeek = LocalDateTime.now().minusDays(7);
		reservation(customer, ReservationStatus.COMPLETED, lastWeek);
		reservation(customer, ReservationStatus.COMPLETED, lastWeek);
		reservation(customer, ReservationStatus.CANCELLED, LocalDateTime.now().plusDays(1));
		Reservation unpaid = reservation(customer, ReservationStatus.CANCELLED_UNPAID, LocalDateTime.now().plusDays(1));
		persist(ReservationPayment.builder().reservation(unpaid).depositPrice(20_000).depositDueAt(lastWeek).build());
		reservation(customer, ReservationStatus.REJECTED, LocalDateTime.now().plusDays(1));

		service.withdraw(customer.getId());

		assertNotNull(users.findById(customer.getId()).orElseThrow().getDeletedAt());
		assertEquals(5, countOwnedBy(Reservation.class, customer));
	}

	// 환불이 끝나지 않은 예약이 있으면 탈퇴를 막고, 환불이 끝나면 탈퇴할 수 있는지 확인한다.
	@Test
	void blocksWithdrawalUntilRefunded() {
		User customer = user(null);
		Long reservationId = pendingRefund(customer);

		assertBlocked(customer, UserErrorCode.REFUND_PENDING);

		transactionTemplate.executeWithoutResult(status -> entityManager
			.find(ReservationPayment.class, reservationId).completeRefund(LocalDateTime.now()));
		service.withdraw(customer.getId());

		assertNotNull(users.findById(customer.getId()).orElseThrow().getDeletedAt());
	}

	// 다른 고객의 환불은 탈퇴를 막지 않는지 확인한다.
	@Test
	void ignoresRefundOfOtherCustomer() {
		pendingRefund(user(null));
		User customer = user(null);

		service.withdraw(customer.getId());

		assertNotNull(users.findById(customer.getId()).orElseThrow().getDeletedAt());
	}

	// 심사 중이거나 승인된 샵이 있는 사장님은 탈퇴를 막는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ShopApprovalStatus.class, names = {"PENDING", "NEEDS_REVISION", "APPROVED"})
	void blocksShopOwner(ShopApprovalStatus approvalStatus) {
		User owner = user(null);
		shop(owner, approvalStatus);

		assertBlocked(owner, UserErrorCode.SHOP_EXISTS);
	}

	// 심사에서 거절된 샵만 있는 사장님은 탈퇴할 수 있는지 확인한다.
	@Test
	void allowsOwnerWithOnlyRejectedShop() {
		User owner = user(null);
		shop(owner, ShopApprovalStatus.REJECTED);

		service.withdraw(owner.getId());

		assertNotNull(users.findById(owner.getId()).orElseThrow().getDeletedAt());
	}

	// 승인된 샵을 삭제한 사장님은 탈퇴할 수 있는지 확인한다.
	@Test
	void allowsOwnerWithOnlyDeletedShop() {
		User owner = user(null);
		Shop shop = shop(owner, ShopApprovalStatus.APPROVED);
		transactionTemplate.executeWithoutResult(status ->
			entityManager.find(Shop.class, shop.getId()).delete(LocalDateTime.now()));

		service.withdraw(owner.getId());

		assertNotNull(users.findById(owner.getId()).orElseThrow().getDeletedAt());
	}

	// 거절된 샵만 있는 사장님이 탈퇴하면 샵에 남은 사장님 개인 휴대폰 번호를 지우는지 확인한다.
	@Test
	void clearsOwnerPhoneOfRejectedShop() {
		User owner = user(null);
		Shop rejected = persist(Shop.builder().user(owner).shopName("민서네일").shopOwnerPhone("01055556666")
			.shopAddress("서울특별시 마포구 양화로 123").approvalStatus(ShopApprovalStatus.REJECTED).build());

		service.withdraw(owner.getId());

		String ownerPhone = entityManager.createQuery(
				"select shop.shopOwnerPhone from Shop shop where shop.id = :shopId", String.class)
			.setParameter("shopId", rejected.getId())
			.getSingleResult();
		assertNull(ownerPhone);
	}

	// 이미 탈퇴한 회원이 다시 요청하면 인증 실패(401)로 처리하는지 확인한다.
	@Test
	void rejectsAlreadyWithdrawnUser() {
		User customer = user(null);
		service.withdraw(customer.getId());

		AuthException exception = assertThrows(AuthException.class, () -> service.withdraw(customer.getId()));

		assertEquals(AuthErrorCode.USER_NOT_FOUND, exception.getErrorCode());
	}

	private void assertBlocked(User user, UserErrorCode expected) {
		refreshTokenService.issue(user);

		CustomException exception = assertThrows(CustomException.class, () -> service.withdraw(user.getId()));

		assertEquals(expected, exception.getErrorCode());
		User unchanged = users.findById(user.getId()).orElseThrow();
		assertNull(unchanged.getDeletedAt());
		assertEquals(1, countOwnedBy(RefreshToken.class, user));
	}

	private long countOwnedBy(Class<?> entity, User user) {
		return entityManager.createQuery(
				"select count(e) from " + entity.getSimpleName() + " e where e.user.id = :userId", Long.class)
			.setParameter("userId", user.getId())
			.getSingleResult();
	}

	private User user(String phone) {
		return persist(User.builder().authProvider(AuthProvider.KAKAO)
			.providerUserId(String.valueOf(KAKAO_IDS.incrementAndGet())).phone(phone).name("김네일").build());
	}

	private Shop shop(User owner, ShopApprovalStatus approvalStatus) {
		return persist(Shop.builder().user(owner)
			.shopName("민서네일").shopAddress("서울특별시 마포구 양화로 123").approvalStatus(approvalStatus).build());
	}

	/** 환불 계좌를 남기고 취소했지만 아직 환불받지 못한 예약을 만든다. */
	private Long pendingRefund(User customer) {
		Reservation reservation = reservation(customer, ReservationStatus.CANCELLED, LocalDateTime.now().plusDays(3));
		ReservationPayment payment = ReservationPayment.builder().reservation(reservation).depositPrice(20_000)
			.depositDueAt(LocalDateTime.now()).build();
		payment.registerRefundAccount("국민은행", "12345678901234", "김네일");
		return persist(payment).getId();
	}

	private Reservation reservation(User customer, ReservationStatus status, LocalDateTime visitStartsAt) {
		Shop shop = shop(user(null), ShopApprovalStatus.APPROVED);
		Designer designer = persist(Designer.builder().shop(shop).name("디자이너").build());
		Estimate estimate = persist(Estimate.builder().user(customer).estimateImageUrl("estimates/1.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of())
			.expiresAt(LocalDateTime.now().plusDays(1)).build());
		EstimateResponse response = persist(EstimateResponse.builder().estimate(estimate).shop(shop)
			.status(EstimateResponseStatus.PROPOSED).build());
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response).designer(designer)
			.startsAt(visitStartsAt).endsAt(visitStartsAt.plusHours(2)).build());
		return persist(Reservation.builder().user(customer).estimateSchedule(schedule).status(status)
			.startsAt(visitStartsAt).endsAt(visitStartsAt.plusHours(2)).build());
	}

	private <T> T persist(T entity) {
		return transactionTemplate.execute(status -> {
			entityManager.persist(entity);
			return entity;
		});
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {User.class, RefreshToken.class, FcmToken.class, Shop.class, Design.class,
		Estimate.class, Reservation.class})
	@EnableJpaRepositories(basePackageClasses = {UserRepository.class, RefreshTokenRepository.class,
		FcmTokenRepository.class, ShopRepository.class, DesignLikeRepository.class, ReservationRepository.class,
		PhoneVerificationRepository.class})
	@Import({UserWithdrawalService.class, RefreshTokenService.class, KakaoUserService.class,
		JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
