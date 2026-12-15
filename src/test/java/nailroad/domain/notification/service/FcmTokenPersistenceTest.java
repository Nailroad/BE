package nailroad.domain.notification.service;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import nailroad.domain.notification.entity.FcmToken;
import nailroad.domain.notification.repository.FcmTokenRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@SpringJUnitConfig(FcmTokenPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class FcmTokenPersistenceTest {

	private static final String TOKEN = "fcm-token-of-this-device";

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "fcm_token_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private FcmTokenService service;
	@Autowired
	private UserRepository users;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@MockitoSpyBean
	private FcmTokenRepository tokens;

	@AfterEach
	void cleanUp() {
		tokens.deleteAll();
		users.deleteAll();
	}

	// 처음 보는 토큰을 등록하면 요청한 사용자의 토큰으로 저장되는지 확인한다.
	@Test
	void registersNewToken() {
		User customer = user("customer");

		service.register(customer.getId(), TOKEN);

		assertEquals(List.of(customer.getId()), ownerIdsOf(TOKEN));
	}

	// 같은 토큰을 다시 등록해도 오류 없이 토큰 행이 하나만 남는지 확인한다.
	@Test
	void registeringSameTokenTwiceKeepsSingleToken() {
		User customer = user("customer");
		service.register(customer.getId(), TOKEN);

		assertDoesNotThrow(() -> service.register(customer.getId(), TOKEN));

		assertEquals(List.of(customer.getId()), ownerIdsOf(TOKEN));
	}

	// 같은 기기에서 다른 계정으로 로그인해 토큰을 등록하면 토큰이 새 계정으로 옮겨지는지 확인한다.
	@Test
	void registeringTokenOfAnotherUserMovesToken() {
		User previous = user("previous");
		User customer = user("customer");
		service.register(previous.getId(), TOKEN);

		service.register(customer.getId(), TOKEN);

		assertEquals(List.of(customer.getId()), ownerIdsOf(TOKEN));
	}

	// 한 사용자가 여러 기기의 토큰을 함께 가질 수 있는지 확인한다.
	@Test
	void userCanHaveTokensOfSeveralDevices() {
		User customer = user("customer");

		service.register(customer.getId(), "phone-token");
		service.register(customer.getId(), "browser-token");

		assertEquals(List.of(customer.getId()), ownerIdsOf("phone-token"));
		assertEquals(List.of(customer.getId()), ownerIdsOf("browser-token"));
	}

	// 등록 확인 직후 다른 요청이 같은 토큰을 먼저 저장해도 오류 없이 요청한 사용자의 토큰 하나만 남는지 확인한다.
	@Test
	void registeringAfterConcurrentInsertKeepsSingleToken() {
		User previous = user("previous");
		User customer = user("customer");
		service.register(previous.getId(), TOKEN);
		Answer<?> realRepository = mockingDetails(tokens).getMockCreationSettings().getDefaultAnswer();
		AtomicBoolean firstCheck = new AtomicBoolean(true);
		doAnswer(invocation -> firstCheck.getAndSet(false) ? 0 : realRepository.answer(invocation))
			.when(tokens).reassign(any(), eq(TOKEN));

		assertDoesNotThrow(() -> service.register(customer.getId(), TOKEN));

		assertEquals(List.of(customer.getId()), ownerIdsOf(TOKEN));
	}

	// 중복이 아닌 이유로 저장에 실패하면 성공으로 처리하지 않고 예외를 던지는지 확인한다.
	@Test
	void failsWhenTokenIsNeitherSavedNorReassigned() {
		long missingUserId = -1L;

		assertThrows(DataIntegrityViolationException.class, () -> service.register(missingUserId, TOKEN));

		assertEquals(List.of(), ownerIdsOf(TOKEN));
	}

	// 내 토큰을 해제하면 토큰 행이 삭제되는지 확인한다.
	@Test
	void unregistersOwnToken() {
		User customer = user("customer");
		service.register(customer.getId(), TOKEN);

		service.unregister(customer.getId(), TOKEN);

		assertEquals(List.of(), ownerIdsOf(TOKEN));
	}

	// 다른 사용자의 토큰은 해제 요청이 와도 삭제하지 않는지 확인한다.
	@Test
	void keepsTokenOfAnotherUserOnUnregister() {
		User owner = user("owner");
		User customer = user("customer");
		service.register(owner.getId(), TOKEN);

		service.unregister(customer.getId(), TOKEN);

		assertEquals(List.of(owner.getId()), ownerIdsOf(TOKEN));
	}

	// 등록되지 않은 토큰을 해제해도 오류 없이 성공하는지 확인한다.
	@Test
	void unregisteringMissingTokenSucceeds() {
		User customer = user("customer");

		assertDoesNotThrow(() -> service.unregister(customer.getId(), TOKEN));
	}

	// 발송 실패로 무효가 된 토큰들을 한 번에 삭제하고 나머지 토큰은 남기는지 확인한다.
	@Test
	void deletesInvalidTokensOnly() {
		User customer = user("customer");
		service.register(customer.getId(), "expired-token");
		service.register(customer.getId(), "valid-token");

		service.deleteInvalidTokens(List.of("expired-token"));

		assertEquals(List.of(), ownerIdsOf("expired-token"));
		assertEquals(List.of(customer.getId()), ownerIdsOf("valid-token"));
	}

	// 삭제할 무효 토큰이 없으면 오류 없이 아무 토큰도 삭제하지 않는지 확인한다.
	@Test
	void deletingNoInvalidTokensKeepsTokens() {
		User customer = user("customer");
		service.register(customer.getId(), TOKEN);

		assertDoesNotThrow(() -> service.deleteInvalidTokens(List.of()));

		assertEquals(List.of(customer.getId()), ownerIdsOf(TOKEN));
	}

	private List<Long> ownerIdsOf(String token) {
		return transactionTemplate.execute(status -> tokens.findAll().stream()
			.filter(fcmToken -> fcmToken.getToken().equals(token))
			.map(FcmToken::getUser)
			.map(User::getId)
			.toList());
	}

	private User user(String providerId) {
		return users.saveAndFlush(User.builder().authProvider(AuthProvider.KAKAO).providerUserId(providerId).build());
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {FcmToken.class, User.class})
	@EnableJpaRepositories(basePackageClasses = {FcmTokenRepository.class, UserRepository.class})
	@Import({FcmTokenService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
