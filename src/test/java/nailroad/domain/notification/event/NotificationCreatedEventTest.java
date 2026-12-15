package nailroad.domain.notification.event;

import java.util.Map;
import nailroad.domain.notification.enums.NotificationType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NotificationCreatedEventTest {

	// 푸시 데이터에 화면 이동에 필요한 알림 종류와 대상 ID를 문자열로 담는지 확인한다.
	@Test
	void pushDataHasTypeAndTargetId() {
		NotificationCreatedEvent event = new NotificationCreatedEvent(7L, NotificationType.RESERVATION_CONFIRMED,
			"title", "body", 17L);

		assertEquals(Map.of("type", "RESERVATION_CONFIRMED", "targetId", "17"), event.pushData());
	}

	// 대상 ID가 없는 알림이면 푸시 데이터에 대상 ID를 넣지 않는지 확인한다.
	@Test
	void pushDataOmitsMissingTargetId() {
		NotificationCreatedEvent event = new NotificationCreatedEvent(7L, NotificationType.RESERVATION_CONFIRMED,
			"title", "body", null);

		assertEquals(Map.of("type", "RESERVATION_CONFIRMED"), event.pushData());
	}
}
