package nailroad.domain.notification.controller;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import nailroad.domain.notification.dto.response.NotificationQueryResponse.ListResponse;
import nailroad.domain.notification.dto.response.NotificationQueryResponse.UnreadResponse;
import nailroad.domain.notification.dto.response.PushSettingResponse;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.service.FcmTokenService;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.notification.service.PushSettingService;
import nailroad.domain.user.entity.User;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationControllerTest {

	private final NotificationService notificationService = mock(NotificationService.class);
	private final PushSettingService pushSettingService = mock(PushSettingService.class);
	private final FcmTokenService fcmTokenService = mock(FcmTokenService.class);
	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new NotificationController(notificationService, pushSettingService, fcmTokenService))
		.setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();
	private final User user = mock(User.class);

	@BeforeEach
	void authenticate() {
		when(user.getId()).thenReturn(7L);
		SecurityContextHolder.getContext()
			.setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
	}

	@AfterEach
	void clearAuthentication() {
		SecurityContextHolder.clearContext();
	}

	// GET /api/v1/notifications가 로그인한 사용자의 알림 목록을 커서와 크기로 조회하는지 확인한다.
	@Test
	void getsNotificationList() throws Exception {
		ListResponse.Item item = new ListResponse.Item(3L, NotificationType.RESERVATION_CONFIRMED,
			"예약이 확정되었어요!", "손네일 10월 29일(수)", 17L, false, LocalDateTime.of(2026, 10, 29, 14, 0));
		when(notificationService.getList(7L, 5L, 10))
			.thenReturn(new ListResponse(List.of(item), 10, true, 3L));

		mockMvc.perform(get("/api/v1/notifications").param("cursor", "5").param("size", "10"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].notificationId").value(3))
			.andExpect(jsonPath("$.result.items[0].type").value("RESERVATION_CONFIRMED"))
			.andExpect(jsonPath("$.result.items[0].isRead").value(false))
			.andExpect(jsonPath("$.result.hasNext").value(true))
			.andExpect(jsonPath("$.result.nextCursor").value(3));
	}

	// 커서와 크기 없이 알림 목록을 요청하면 기본값 결정을 서비스에 맡기는지 확인한다.
	@Test
	void getsFirstNotificationPageWithoutParameters() throws Exception {
		when(notificationService.getList(7L, null, null))
			.thenReturn(new ListResponse(List.of(), 20, false, null));

		mockMvc.perform(get("/api/v1/notifications"))
			.andExpect(status().isOk());

		verify(notificationService).getList(7L, null, null);
	}

	// GET /api/v1/notifications/unread가 로그인한 사용자의 안 읽은 알림 여부를 응답하는지 확인한다.
	@Test
	void getsUnreadNotification() throws Exception {
		when(notificationService.getUnread(7L)).thenReturn(new UnreadResponse(true));

		mockMvc.perform(get("/api/v1/notifications/unread"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.hasUnread").value(true));
	}

	// PATCH /api/v1/notifications/read가 로그인한 사용자의 선택한 알림 읽음 처리를 요청하는지 확인한다.
	@Test
	void readsSelectedNotifications() throws Exception {
		mockMvc.perform(patch("/api/v1/notifications/read")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"notificationIds\": [5, 4]}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value("COMMON200"));

		verify(notificationService).read(7L, List.of(5L, 4L));
	}

	// 읽음 처리할 알림 ID가 없거나 비어 있거나 너무 많으면 읽음 처리하지 않고 입력값 오류를 반환하는지 확인한다.
	@ParameterizedTest
	@MethodSource("invalidReadRequests")
	void rejectsInvalidReadRequest(String body) throws Exception {
		mockMvc.perform(patch("/api/v1/notifications/read")
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verifyNoInteractions(notificationService);
	}

	static Stream<String> invalidReadRequests() {
		String tooMany = LongStream.rangeClosed(1, 101).mapToObj(String::valueOf).collect(Collectors.joining(","));
		return Stream.of("{}", "{\"notificationIds\": []}", "{\"notificationIds\": [null]}",
			"{\"notificationIds\": [" + tooMany + "]}");
	}

	// DELETE /api/v1/notifications/{notificationId}가 로그인한 사용자의 알림 삭제를 요청하는지 확인한다.
	@Test
	void deletesNotification() throws Exception {
		mockMvc.perform(delete("/api/v1/notifications/5"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value("COMMON200"));

		verify(notificationService).delete(7L, 5L);
	}

	// PUT /api/v1/notifications/fcm-token이 로그인한 사용자의 기기 토큰 등록을 요청하는지 확인한다.
	@Test
	void registersFcmToken() throws Exception {
		mockMvc.perform(put("/api/v1/notifications/fcm-token")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"token\": \"device-token\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value("COMMON200"));

		verify(fcmTokenService).register(7L, "device-token");
	}

	// DELETE /api/v1/notifications/fcm-token이 로그인한 사용자의 기기 토큰 해제를 요청하는지 확인한다.
	@Test
	void unregistersFcmToken() throws Exception {
		mockMvc.perform(delete("/api/v1/notifications/fcm-token")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"token\": \"device-token\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value("COMMON200"));

		verify(fcmTokenService).unregister(7L, "device-token");
	}

	// 토큰이 없거나 비어 있거나 너무 길면 등록하지 않고 입력값 오류를 반환하는지 확인한다.
	@ParameterizedTest
	@MethodSource("invalidFcmTokenRequests")
	void rejectsInvalidFcmTokenRequest(String body) throws Exception {
		mockMvc.perform(put("/api/v1/notifications/fcm-token")
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verifyNoInteractions(fcmTokenService);
	}

	static Stream<String> invalidFcmTokenRequests() {
		return Stream.of("{}", "{\"token\": \" \"}", "{\"token\": \"" + "a".repeat(1025) + "\"}");
	}

	// GET /api/v1/notifications/push-setting이 로그인한 사용자의 푸시 알림 수신 여부를 응답하는지 확인한다.
	@Test
	void getsPushSetting() throws Exception {
		when(user.isPushEnabled()).thenReturn(true);

		mockMvc.perform(get("/api/v1/notifications/push-setting"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.pushEnabled").value(true));
	}

	// PATCH /api/v1/notifications/push-setting이 로그인한 사용자 ID와 요청한 수신 여부로 변경을 요청하는지 확인한다.
	@Test
	void changesPushSetting() throws Exception {
		when(pushSettingService.change(7L, true)).thenReturn(new PushSettingResponse(true));

		mockMvc.perform(patch("/api/v1/notifications/push-setting")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"pushEnabled\": true}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.pushEnabled").value(true));

		verify(pushSettingService).change(7L, true);
	}

	// 수신 여부 값이 없으면 푸시 설정을 바꾸지 않고 입력값 오류를 반환하는지 확인한다.
	@Test
	void rejectsChangeWithoutPushEnabled() throws Exception {
		mockMvc.perform(patch("/api/v1/notifications/push-setting")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verifyNoInteractions(pushSettingService);
	}
}
