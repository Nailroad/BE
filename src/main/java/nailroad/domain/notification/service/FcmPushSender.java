package nailroad.domain.notification.service;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import com.google.firebase.messaging.SendResponse;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** 여러 기기 토큰에 FCM 푸시를 보내고, 더 이상 쓸 수 없는 토큰을 정리한다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class FcmPushSender {

	/** 앱이 삭제되었거나 형식이 잘못된 토큰이다. 다시 보내도 실패하므로 삭제한다. */
	private static final Set<MessagingErrorCode> INVALID_TOKEN_ERRORS =
		Set.of(MessagingErrorCode.UNREGISTERED, MessagingErrorCode.INVALID_ARGUMENT);

	private final FirebaseMessaging firebaseMessaging;
	private final FcmTokenService fcmTokenService;

	/** 푸시 발송 실패가 알림 저장이나 예약 처리를 실패시키지 않도록 예외를 던지지 않는다. */
	public void send(List<String> tokens, String title, String body, Map<String, String> data) {
		if (tokens.isEmpty()) {
			return;
		}
		MulticastMessage message = MulticastMessage.builder()
			.addAllTokens(tokens)
			.setNotification(Notification.builder().setTitle(title).setBody(body).build())
			.putAllData(data)
			.build();
		try {
			BatchResponse response = firebaseMessaging.sendEachForMulticast(message);
			deleteInvalidTokens(tokens, response.getResponses());
		} catch (FirebaseMessagingException exception) {
			log.warn("FCM 푸시 발송에 실패했습니다.", exception);
		}
	}

	/** FCM은 보낸 토큰 순서대로 결과를 돌려주므로, 같은 순서의 토큰을 실패한 토큰으로 본다. */
	private void deleteInvalidTokens(List<String> tokens, List<SendResponse> responses) {
		List<String> invalidTokens = IntStream.range(0, responses.size())
			.filter(index -> isInvalidToken(responses.get(index)))
			.mapToObj(tokens::get)
			.toList();
		fcmTokenService.deleteInvalidTokens(invalidTokens);
	}

	private boolean isInvalidToken(SendResponse response) {
		return !response.isSuccessful()
			&& INVALID_TOKEN_ERRORS.contains(response.getException().getMessagingErrorCode());
	}
}
