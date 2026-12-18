package nailroad.domain.notification.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import nailroad.domain.notification.entity.FcmToken;
import nailroad.domain.notification.entity.Notification;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.event.NotificationPushListener;
import nailroad.domain.notification.repository.FcmTokenRepository;
import nailroad.domain.notification.repository.NotificationRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.AsyncConfig;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

@SpringJUnitConfig(NotificationCreationPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class NotificationCreationPersistenceTest {

	private static final String TITLE = "예약이 확정되었어요!";
	private static final String BODY = "손네일 10월 29일(수)";
	private static final Map<String, String> DATA = Map.of("type", "RESERVATION_CONFIRMED", "targetId", "17");

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "notification_creation_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private NotificationService service;
	@Autowired
	private NotificationRepository notifications;
	@Autowired
	private FcmTokenRepository tokens;
	@Autowired
	private UserRepository users;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@MockitoBean
	private FcmPushSender pushSender;

	@AfterEach
	void cleanUp() {
		notifications.deleteAll();
		tokens.deleteAll();
		users.deleteAll();
	}

	// 알림을 만들면 받는 사람에게 읽지 않은 알림으로 저장되는지 확인한다.
	@Test
	void savesUnreadNotification() {
		User receiver = user("receiver", true);

		notifyReservationConfirmed(receiver);

		Notification notification = transactionTemplate.execute(status -> {
			Notification saved = notifications.findAll().getFirst();
			saved.getUser().getId();
			return saved;
		});
		assertEquals(1, notifications.count());
		assertEquals(receiver.getId(), notification.getUser().getId());
		assertEquals(NotificationType.RESERVATION_CONFIRMED, notification.getType());
		assertEquals(TITLE, notification.getTitle());
		assertEquals(BODY, notification.getBody());
		assertEquals(17L, notification.getTargetId());
		assertFalse(notification.isRead());
	}

	// 푸시를 켠 받는 사람의 모든 기기에 제목, 본문, 이동 정보를 담아 푸시를 보내는지 확인한다.
	@Test
	void pushesToAllDevicesOfReceiver() {
		User receiver = user("receiver", true);
		token(receiver, "phone");
		token(receiver, "browser");
		token(user("another", true), "another-phone");

		notifyReservationConfirmed(receiver);

		ArgumentCaptor<List<String>> sentTokens = tokensCaptor();
		verify(pushSender, timeout(2000)).send(sentTokens.capture(), eq(TITLE), eq(BODY), eq(DATA));
		assertEquals(Set.of("phone", "browser"), Set.copyOf(sentTokens.getValue()));
	}

	// 푸시를 끈 사용자에게는 기기 토큰이 있어도 푸시를 보내지 않는지 확인한다.
	@Test
	void skipsPushWhenReceiverTurnedPushOff() {
		User receiver = user("receiver", false);
		token(receiver, "phone");

		notifyReservationConfirmed(receiver);

		verify(pushSender, timeout(2000)).send(eq(List.of()), eq(TITLE), eq(BODY), eq(DATA));
	}

	// 알림을 만든 트랜잭션이 롤백되면 알림도 저장되지 않고 푸시도 보내지 않는지 확인한다.
	@Test
	void skipsPushWhenTransactionRollsBack() {
		User receiver = user("receiver", true);
		token(receiver, "phone");

		transactionTemplate.executeWithoutResult(status -> {
			notifyReservationConfirmed(receiver);
			status.setRollbackOnly();
		});

		verify(pushSender, after(500).never()).send(anyList(), anyString(), anyString(), anyMap());
		assertEquals(0, notifications.count());
	}

	// 바깥 트랜잭션 안에서 알림을 만들면 그 트랜잭션이 커밋된 뒤에 푸시를 보내는지 확인한다.
	@Test
	void pushesAfterOuterTransactionCommits() {
		User receiver = user("receiver", true);
		token(receiver, "phone");

		transactionTemplate.executeWithoutResult(status -> {
			notifyReservationConfirmed(receiver);
			verify(pushSender, after(300).never()).send(any(), any(), any(), any());
		});

		verify(pushSender, timeout(2000)).send(eq(List.of("phone")), eq(TITLE), eq(BODY), eq(DATA));
	}

	// 탈퇴한 회원에게는 알림을 저장하지도, 푸시를 보내지도 않는지 확인한다(탈퇴가 지운 알림이 다시 생기지 않게).
	@Test
	void skipsWithdrawnReceiver() {
		User receiver = user("receiver", true);
		receiver.withdraw(java.time.LocalDateTime.now());
		users.saveAndFlush(receiver);

		notifyReservationConfirmed(receiver);

		assertEquals(0, notifications.count());
		verify(pushSender, after(500).never()).send(anyList(), anyString(), anyString(), anyMap());
	}

	private void notifyReservationConfirmed(User receiver) {
		service.notify(receiver.getId(), NotificationType.RESERVATION_CONFIRMED, TITLE, BODY, 17L);
	}

	@SuppressWarnings("unchecked")
	private ArgumentCaptor<List<String>> tokensCaptor() {
		return ArgumentCaptor.forClass(List.class);
	}

	private User user(String providerId, boolean pushEnabled) {
		return users.saveAndFlush(User.builder().authProvider(AuthProvider.KAKAO).providerUserId(providerId)
			.pushEnabled(pushEnabled).build());
	}

	private void token(User user, String token) {
		tokens.saveAndFlush(FcmToken.builder().user(user).token(token).build());
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {Notification.class, User.class})
	@EnableJpaRepositories(basePackageClasses = {NotificationRepository.class, UserRepository.class})
	@Import({NotificationService.class, NotificationPushListener.class, AsyncConfig.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
