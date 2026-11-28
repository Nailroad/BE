package nailroad.domain.notification.service;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FcmPushSenderTest {

	private final FirebaseMessaging firebaseMessaging = mock(FirebaseMessaging.class);
	private final FcmTokenService fcmTokenService = mock(FcmTokenService.class);
	private final FcmPushSender sender = new FcmPushSender(firebaseMessaging, fcmTokenService);

	// 만료되었거나 잘못된 토큰으로 발송에 실패하면 그 토큰만 삭제하는지 확인한다.
	@Test
	void deletesUnregisteredAndInvalidTokens() throws Exception {
		BatchResponse response = response(success(), failure(MessagingErrorCode.UNREGISTERED),
			failure(MessagingErrorCode.INVALID_ARGUMENT), failure(MessagingErrorCode.UNAVAILABLE));
		when(firebaseMessaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(response);

		sender.send(List.of("valid", "unregistered", "invalid", "temporarily-failed"), "예약이 확정되었어요!",
			"손네일 10월 29일(수)", Map.of("type", "RESERVATION_CONFIRMED", "targetId", "17"));

		verify(fcmTokenService).deleteInvalidTokens(List.of("unregistered", "invalid"));
	}

	// 모든 토큰에 발송하면 어떤 토큰도 삭제하지 않는지 확인한다.
	@Test
	void keepsTokensWhenAllSucceed() throws Exception {
		BatchResponse response = response(success(), success());
		when(firebaseMessaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(response);

		sender.send(List.of("phone", "browser"), "title", "body", Map.of());

		verify(firebaseMessaging).sendEachForMulticast(any(MulticastMessage.class));
		verify(fcmTokenService).deleteInvalidTokens(List.of());
	}

	// FCM 요청 자체가 실패해도 예외를 던지지 않고 토큰도 삭제하지 않는지 확인한다.
	@Test
	void ignoresRequestFailure() throws Exception {
		when(firebaseMessaging.sendEachForMulticast(any(MulticastMessage.class)))
			.thenThrow(mock(FirebaseMessagingException.class));

		assertDoesNotThrow(() -> sender.send(List.of("phone"), "title", "body", Map.of()));

		verifyNoInteractions(fcmTokenService);
	}

	// 보낼 토큰이 없으면 FCM을 호출하지 않는지 확인한다.
	@Test
	void skipsWhenNoTokens() {
		sender.send(List.of(), "title", "body", Map.of());

		verifyNoInteractions(firebaseMessaging, fcmTokenService);
	}

	private BatchResponse response(SendResponse... responses) {
		BatchResponse response = mock(BatchResponse.class);
		when(response.getResponses()).thenReturn(List.of(responses));
		return response;
	}

	private SendResponse success() {
		SendResponse response = mock(SendResponse.class);
		when(response.isSuccessful()).thenReturn(true);
		return response;
	}

	private SendResponse failure(MessagingErrorCode errorCode) {
		FirebaseMessagingException exception = mock(FirebaseMessagingException.class);
		when(exception.getMessagingErrorCode()).thenReturn(errorCode);
		SendResponse response = mock(SendResponse.class);
		when(response.isSuccessful()).thenReturn(false);
		when(response.getException()).thenReturn(exception);
		return response;
	}
}
