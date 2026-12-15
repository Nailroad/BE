package nailroad.domain.notification.event;

import java.util.HashMap;
import java.util.Map;
import nailroad.domain.notification.enums.NotificationType;

public record NotificationCreatedEvent(Long receiverId, NotificationType type, String title, String body, Long targetId) {

	/** 푸시를 눌렀을 때 이동할 화면을 프론트가 정할 수 있도록 알림 종류와 대상 ID를 담는다. FCM 데이터 값은 문자열만 허용한다. */
	public Map<String, String> pushData() {
		Map<String, String> data = new HashMap<>();
		data.put("type", type.name());
		if (targetId != null) {
			data.put("targetId", targetId.toString());
		}
		return data;
	}
}
