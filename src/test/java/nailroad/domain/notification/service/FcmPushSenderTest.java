package nailroad.domain.notification.service;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FcmPushSenderTest {

	private final FirebaseMessaging firebaseMessaging = mock(FirebaseMessaging.class);
	private final FcmTokenService fcmTokenService = mock(FcmTokenService.class);
	private final FcmPushSender sender = new FcmPushSender(firebaseMessaging, fcmTokenService);

	// 등록이 해제된 토큰만 삭제하고, 메시지 오류나 일시 오류, 원인을 알 수 없는(null) 오류의 토큰은 남기는지 확인한다.
	@Test
	void deletesUnregisteredTokensOnly() throws Exception {
		BatchResponse response = response(success(), failure(MessagingErrorCode.UNREGISTERED),
			failure(MessagingErrorCode.INVALID_ARGUMENT), failure(MessagingErrorCode.UNAVAILABLE), failure(null));
		when(firebaseMessaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(response);

		sender.send(List.of("valid", "unregistered", "invalid-argument", "temporarily-failed", "network-failed"),
			"예약이 확정되었어요!", "손네일 10월 29일(수)", Map.of("type", "RESERVATION_CONFIRMED", "targetId", "17"));

		verify(fcmTokenService).deleteInvalidTokens(List.of("unregistered"));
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

	// 토큰별 발송 실패는 예외로 오지 않으므로 원인을 로그로 남기고, 삭제할 토큰의 실패는 남기지 않는지 확인한다.
	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void logsFailuresExceptUnregistered(CapturedOutput output) throws Exception {
		BatchResponse response = response(success(), failure(MessagingErrorCode.UNREGISTERED, "unregistered-cause"),
			failure(MessagingErrorCode.INVALID_ARGUMENT, "invalid-argument-cause"), failure(null, "network-cause"));
		when(firebaseMessaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(response);

		sender.send(List.of("valid", "unregistered", "invalid-argument", "network-failed"), "title", "body", Map.of());

		assertTrue(output.getOut().contains("invalid-argument-cause"));
		assertTrue(output.getOut().contains("network-cause"));
		assertFalse(output.getOut().contains("unregistered-cause"));
	}

	// 무효 토큰 삭제가 실패해도 예외를 던지지 않고, 다시 발송하지도 않는지 확인한다.
	@Test
	void ignoresTokenCleanupFailure() throws Exception {
		BatchResponse response = response(failure(MessagingErrorCode.UNREGISTERED));
		when(firebaseMessaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(response);
		doThrow(new DataAccessResourceFailureException("DB 연결 실패"))
			.when(fcmTokenService).deleteInvalidTokens(any());

		assertDoesNotThrow(() -> sender.send(List.of("unregistered"), "title", "body", Map.of()));

		verify(firebaseMessaging).sendEachForMulticast(any(MulticastMessage.class));
	}

	// FCM이 한 번에 허용하는 500개를 넘어 메시지를 만들 수 없어도 예외를 던지지 않는지 확인한다.
	@Test
	void ignoresMessageBuildFailure() {
		List<String> tooManyTokens = Collections.nCopies(501, "token");

		assertDoesNotThrow(() -> sender.send(tooManyTokens, "title", "body", Map.of()));

		verifyNoInteractions(firebaseMessaging, fcmTokenService);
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
		return failure(errorCode, "cause");
	}

	private SendResponse failure(MessagingErrorCode errorCode, String message) {
		FirebaseMessagingException exception = mock(FirebaseMessagingException.class);
		when(exception.getMessagingErrorCode()).thenReturn(errorCode);
		when(exception.toString()).thenReturn(message);
		SendResponse response = mock(SendResponse.class);
		when(response.isSuccessful()).thenReturn(false);
		when(response.getException()).thenReturn(exception);
		return response;
	}
}
