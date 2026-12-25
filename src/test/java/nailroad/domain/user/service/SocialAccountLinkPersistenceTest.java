package nailroad.domain.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nailroad.domain.auth.entity.RefreshToken;
import nailroad.domain.auth.repository.RefreshTokenRepository;
import nailroad.domain.auth.service.GoogleUserService;
import nailroad.domain.auth.service.KakaoUserService;
import nailroad.domain.auth.service.RefreshTokenService;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.notification.entity.FcmToken;
import nailroad.domain.notification.repository.FcmTokenRepository;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.code.PhoneErrorCode;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.exception.PhoneException;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.Test;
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

@SpringJUnitConfig(SocialAccountLinkPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.jwt.secret=test-secret-32-bytes-minimum-length"
})
class SocialAccountLinkPersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "social_account_link_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private PhoneVerificationService phoneVerificationService;
	@Autowired
	private UserWithdrawalService withdrawalService;
	@Autowired
	private RefreshTokenService refreshTokenService;
	@Autowired
	private KakaoUserService kakaoUserService;
	@Autowired
	private GoogleUserService googleUserService;
	@Autowired
	private UserRepository users;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private CapturingSender sender;

	// 카카오 회원이 구글로 로그인해 같은 번호를 인증하면 같은 회원이 되고, 로그인 쿠키도 그 회원으로 이어지는지 확인한다.
	@Test
	void linksGoogleToKakaoMemberWithSamePhone() {
		User member = join(kakao(1L), "01011110001");
		User signingUp = google("g-1");
		String refreshToken = refreshTokenService.issue(signingUp);

		assertTrue(verifyPhone(signingUp, "010-1111-0001"));

		assertEquals(member.getId(), google("g-1").getId());
		assertEquals(member.getId(), kakao(1L).getId());
		assertEquals(member.getId(), refreshTokenService.currentUser(refreshToken).getId());
		assertTrue(users.findById(signingUp.getId()).isEmpty());
	}

	// 구글로 먼저 가입한 회원이 카카오로 로그인해도 똑같이 연결되는지 확인한다.
	@Test
	void linksKakaoToGoogleMemberWithSamePhone() {
		User member = join(google("g-2"), "01011110002");

		assertTrue(verifyPhone(kakao(2L), "01011110002"));

		assertEquals(member.getId(), kakao(2L).getId());
	}

	// 처음 쓰는 번호면 연결하지 않고 가입을 이어가는지 확인한다.
	@Test
	void keepsSigningUpWithNewPhone() {
		User signingUp = google("g-3");

		assertFalse(verifyPhone(signingUp, "01011110003"));

		assertEquals(signingUp.getId(), google("g-3").getId());
	}

	// 같은 소셜의 다른 계정은 번호 주인이 바뀐 경우일 수 있어 기존 회원에 연결하지 않는지 확인한다.
	@Test
	void doesNotLinkAnotherAccountOfSameProvider() {
		User member = join(kakao(4L), "01011110004");
		User another = kakao(5L);

		assertFalse(verifyPhone(another, "01011110004"));

		assertNotEquals(member.getId(), kakao(5L).getId());
	}

	// 이미 연결된 구글 계정이 있으면 다른 구글 계정은 연결하지 않는지 확인한다.
	@Test
	void doesNotReplaceLinkedAccount() {
		User member = join(kakao(6L), "01011110006");
		assertTrue(verifyPhone(google("g-6"), "01011110006"));

		assertFalse(verifyPhone(google("g-7"), "01011110006"));

		assertEquals(member.getId(), google("g-6").getId());
		assertNotEquals(member.getId(), google("g-7").getId());
	}

	// 인증번호가 틀리면 연결하지 않는지 확인한다.
	@Test
	void doesNotLinkWithWrongCode() {
		join(kakao(8L), "01011110008");
		User signingUp = google("g-8");
		phoneVerificationService.send(signingUp.getId(), "01011110008");
		String wrong = sender.codes.get("01011110008").equals("000000") ? "000001" : "000000";

		PhoneException exception = assertThrows(PhoneException.class,
			() -> phoneVerificationService.verify(signingUp.getId(), "01011110008", wrong));

		assertEquals(PhoneErrorCode.CODE_INVALID, exception.getErrorCode());
		assertEquals(signingUp.getId(), google("g-8").getId());
	}

	// 탈퇴하면 연결된 소셜 계정도 지워져, 다시 로그인하면 새 계정이 되는지 확인한다.
	@Test
	void withdrawalRemovesLinkedAccount() {
		User member = join(kakao(9L), "01011110009");
		assertTrue(verifyPhone(google("g-9"), "01011110009"));

		withdrawalService.withdraw(member.getId());

		assertNotEquals(member.getId(), google("g-9").getId());
		assertNotEquals(member.getId(), kakao(9L).getId());
	}

	private User kakao(long id) {
		return kakaoUserService.findOrCreate(new DefaultOAuth2User(List.of(), Map.of("id", id), "id"));
	}

	private User google(String sub) {
		return googleUserService.findOrCreate(new DefaultOAuth2User(List.of(), Map.of("sub", sub), "sub"));
	}

	private User join(User user, String phone) {
		return transactionTemplate.execute(status -> {
			User found = users.findById(user.getId()).orElseThrow();
			found.completeOnboarding(AccountType.CUSTOMER, "김네일", phone, LocalDateTime.now());
			return found;
		});
	}

	private boolean verifyPhone(User user, String phone) {
		phoneVerificationService.send(user.getId(), phone);
		return phoneVerificationService.verify(user.getId(), phone, sender.codes.get(phone.replace("-", "")));
	}

	static class CapturingSender implements PhoneCodeSender {
		private final Map<String, String> codes = new HashMap<>();

		@Override
		public void send(String phone, String code) {
			codes.put(phone, code);
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {User.class, RefreshToken.class, FcmToken.class, Shop.class, Design.class,
		Estimate.class, Reservation.class})
	@EnableJpaRepositories(basePackageClasses = {UserRepository.class, RefreshTokenRepository.class,
		FcmTokenRepository.class, ShopRepository.class, DesignLikeRepository.class, ReservationRepository.class})
	@Import({PhoneVerificationService.class, SocialAccountLinkService.class, PhoneNumberLock.class,
		UserWithdrawalService.class, RefreshTokenService.class, KakaoUserService.class, GoogleUserService.class,
		CapturingSender.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
