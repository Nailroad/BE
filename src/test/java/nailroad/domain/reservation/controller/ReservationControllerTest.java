package nailroad.domain.reservation.controller;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.request.ReservationCreateRequest;
import nailroad.domain.reservation.dto.response.ReservationCreateResponse;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReservationControllerTest {

	private final ReservationService reservationService = mock(ReservationService.class);
	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new ReservationController(reservationService))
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

	// POST /api/v1/reservations가 로그인한 사용자의 예약 신청을 요청하고, 만든 예약 ID를 201로 응답하는지 확인한다.
	@Test
	void requestsReservation() throws Exception {
		ReservationCreateRequest request = new ReservationCreateRequest(3L, LocalDateTime.of(2026, 12, 12, 13, 30));
		when(reservationService.request(7L, request)).thenReturn(new ReservationCreateResponse(11L));

		mockMvc.perform(post("/api/v1/reservations")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"estimateScheduleId\": 3, \"startsAt\": \"2026-12-12T13:30:00\"}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.code").value("COMMON201"))
			.andExpect(jsonPath("$.result.reservationId").value(11));
	}

	// 일정 ID나 시작 시각이 없으면 신청하지 않고 입력값 오류를 반환하는지 확인한다.
	@ParameterizedTest
	@MethodSource("missingFields")
	void rejectsMissingFields(String body) throws Exception {
		mockMvc.perform(post("/api/v1/reservations").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verifyNoInteractions(reservationService);
	}

	static Stream<String> missingFields() {
		return Stream.of("{\"startsAt\": \"2026-12-12T13:30:00\"}", "{\"estimateScheduleId\": 3}");
	}

	// 시작 시각 형식이 잘못되면 신청하지 않고 잘못된 요청으로 응답하는지 확인한다.
	@Test
	void rejectsMalformedStartsAt() throws Exception {
		mockMvc.perform(post("/api/v1/reservations")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"estimateScheduleId\": 3, \"startsAt\": \"12월 12일 13:30\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON400"));

		verifyNoInteractions(reservationService);
	}

	// 신청할 수 없는 예약이면 서비스의 오류 코드를 그대로 응답하는지 확인한다.
	@Test
	void respondsWithReservationError() throws Exception {
		ReservationCreateRequest request = new ReservationCreateRequest(3L, LocalDateTime.of(2026, 12, 12, 13, 30));
		when(reservationService.request(7L, request))
			.thenThrow(new CustomException(ReservationErrorCode.ACTIVE_RESERVATION_EXISTS));

		mockMvc.perform(post("/api/v1/reservations")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"estimateScheduleId\": 3, \"startsAt\": \"2026-12-12T13:30:00\"}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("RESERVATION_ACTIVE_EXISTS409"));
	}
}
