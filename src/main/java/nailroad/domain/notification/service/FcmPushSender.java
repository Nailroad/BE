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
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** 여러 기기 토큰에 FCM 푸시를 보내고, 더 이상 쓸 수 없는 토큰을 정리한다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class FcmPushSender {

	private final FirebaseMessaging firebaseMessaging;
	private final FcmTokenService fcmTokenService;

	/** 푸시 발송 실패가 알림 저장이나 예약 처리를 실패시키지 않도록 예외를 던지지 않는다. */
	public void send(List<String> tokens, String title, String body, Map<String, String> data) {
		if (tokens.isEmpty()) {
			return;
		}
		try {
			MulticastMessage message = MulticastMessage.builder()
				.addAllTokens(tokens)
				.setNotification(Notification.builder().setTitle(title).setBody(body).build())
				.putAllData(data)
				.build();
			BatchResponse response = firebaseMessaging.sendEachForMulticast(message);
			logFailures(response.getResponses());
			deleteInvalidTokens(tokens, response.getResponses());
		} catch (FirebaseMessagingException | RuntimeException exception) {
			log.warn("FCM 푸시 처리에 실패했습니다.", exception);
		}
	}

	/** 네트워크 오류나 권한 오류도 예외가 아니라 토큰별 실패 결과로 오므로 직접 로그를 남긴다. */
	private void logFailures(List<SendResponse> responses) {
		responses.stream()
			.filter(response -> !response.isSuccessful() && !isInvalidToken(response))
			.forEach(response -> log.warn("FCM 푸시 발송에 실패했습니다.", response.getException()));
	}

	/** FCM은 보낸 토큰 순서대로 결과를 돌려주므로, 같은 순서의 토큰을 실패한 토큰으로 본다. */
	private void deleteInvalidTokens(List<String> tokens, List<SendResponse> responses) {
		List<String> invalidTokens = IntStream.range(0, responses.size())
			.filter(index -> isInvalidToken(responses.get(index)))
			.mapToObj(tokens::get)
			.toList();
		fcmTokenService.deleteInvalidTokens(invalidTokens);
	}

	/** 앱 삭제 등으로 등록이 해제된 토큰만 삭제한다. INVALID_ARGUMENT는 메시지 오류일 수도 있어 삭제하지 않는다. */
	private boolean isInvalidToken(SendResponse response) {
		return !response.isSuccessful()
			&& response.getException().getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED;
	}
}
