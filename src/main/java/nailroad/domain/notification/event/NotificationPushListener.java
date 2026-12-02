package nailroad.domain.notification.event;

import lombok.RequiredArgsConstructor;
import nailroad.domain.notification.repository.FcmTokenRepository;
import nailroad.domain.notification.service.FcmPushSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class NotificationPushListener {

	private final FcmTokenRepository fcmTokenRepository;
	private final FcmPushSender fcmPushSender;

	/** 알림을 저장한 트랜잭션이 커밋된 뒤에만 보낸다. 롤백되면 보내지 않고, FCM 응답을 기다리느라 요청 응답이 늦어지지 않게 비동기로 보낸다. */
	@Async
	@TransactionalEventListener
	public void push(NotificationCreatedEvent event) {
		fcmPushSender.send(fcmTokenRepository.findPushTokens(event.receiverId()), event.title(), event.body(),
			event.pushData());
	}
}
