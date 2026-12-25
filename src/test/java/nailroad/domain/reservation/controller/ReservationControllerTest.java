package nailroad.domain.reservation.controller;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.request.RefundAccountRequest;
import nailroad.domain.reservation.dto.request.ReservationCreateRequest;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.CurrentResponse;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.Deposit;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.PastListResponse;
import nailroad.domain.reservation.dto.response.ReservationCancelResponse;
import nailroad.domain.reservation.dto.response.ReservationCreateResponse;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.service.CustomerReservationService;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReservationControllerTest {

	private static final LocalDateTime STARTS_AT = LocalDateTime.of(2026, 12, 13, 15, 30);
	private static final String IMAGE_URL = "https://cdn.nailroad.test/estimates/nail.jpg";

	private final ReservationService reservationService = mock(ReservationService.class);
	private final CustomerReservationService customerReservationService = mock(CustomerReservationService.class);
	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new ReservationController(reservationService, customerReservationService))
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

	// GET /api/v1/reservations/current가 로그인한 고객의 진행 중인 예약을 예약금 정보와 함께 응답하는지 확인한다.
	@Test
	void getsCurrentReservation() throws Exception {
		when(customerReservationService.getCurrent(7L)).thenReturn(new CurrentResponse(11L,
			ReservationStatus.DEPOSIT_PENDING, "손샘물", IMAGE_URL, STARTS_AT, 75,
			new Deposit(20_000, LocalDateTime.of(2026, 12, 12, 20, 0), "국민은행", "123-456-789012", "네일로드")));

		mockMvc.perform(get("/api/v1/reservations/current"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.reservationId").value(11))
			.andExpect(jsonPath("$.result.status").value("DEPOSIT_PENDING"))
			.andExpect(jsonPath("$.result.shopName").value("손샘물"))
			.andExpect(jsonPath("$.result.durationMinutes").value(75))
			.andExpect(jsonPath("$.result.deposit.price").value(20000))
			.andExpect(jsonPath("$.result.deposit.accountNumber").value("123-456-789012"));
	}

	// 진행 중인 예약이 없으면 result를 null로 응답하는지 확인한다.
	@Test
	void respondsNullWithoutCurrentReservation() throws Exception {
		mockMvc.perform(get("/api/v1/reservations/current"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result").isEmpty());
	}

	// GET /api/v1/reservations/past가 로그인한 고객의 지난 예약을 커서(마지막 예약 ID)와 크기로 조회하는지 확인한다.
	@Test
	void getsPastReservations() throws Exception {
		when(customerReservationService.getPast(7L, 15L, 2)).thenReturn(new PastListResponse(List.of(
			new PastListResponse.Item(11L, ReservationStatus.COMPLETED, "손샘물", "서울특별시 서대문구 이대로 21", IMAGE_URL,
				STARTS_AT, 68_000, true)), 2, true, 11L));

		mockMvc.perform(get("/api/v1/reservations/past").param("cursor", "15").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].status").value("COMPLETED"))
			.andExpect(jsonPath("$.result.items[0].shopAddress").value("서울특별시 서대문구 이대로 21"))
			.andExpect(jsonPath("$.result.items[0].price").value(68000))
			.andExpect(jsonPath("$.result.items[0].isReviewed").value(true))
			.andExpect(jsonPath("$.result.hasNext").value(true))
			.andExpect(jsonPath("$.result.nextCursor").value(11));
	}

	// GET /api/v1/reservations/{reservationId}가 로그인한 고객의 예약 상세를 응답하는지 확인한다.
	@Test
	void getsReservationDetail() throws Exception {
		when(customerReservationService.getDetail(7L, 11L)).thenReturn(new DetailResponse(11L,
			ReservationStatus.CANCELLED, "손샘물", IMAGE_URL, true, 5, RemovalType.SAME_SALON,
			List.of(RemovalItem.GEL, RemovalItem.EXTENSION), "짧게 해주세요.", STARTS_AT, 68_000, 75,
			null, CancelledBy.ADMIN, "샵 사정으로 시술이 어렵습니다.", true));

		mockMvc.perform(get("/api/v1/reservations/11"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.reservationId").value(11))
			.andExpect(jsonPath("$.result.extensionRequired").value(true))
			.andExpect(jsonPath("$.result.extensionCount").value(5))
			.andExpect(jsonPath("$.result.removalType").value("SAME_SALON"))
			.andExpect(jsonPath("$.result.removalItems[1]").value("EXTENSION"))
			.andExpect(jsonPath("$.result.customerRequest").value("짧게 해주세요."))
			.andExpect(jsonPath("$.result.price").value(68000))
			.andExpect(jsonPath("$.result.cancelledBy").value("ADMIN"))
			.andExpect(jsonPath("$.result.cancelReason").value("샵 사정으로 시술이 어렵습니다."))
			.andExpect(jsonPath("$.result.refundable").value(true));
	}

	// 본인 예약이 아니면 서비스의 찾을 수 없음 오류를 그대로 응답하는지 확인한다.
	@Test
	void respondsNotFoundForOthersReservation() throws Exception {
		when(customerReservationService.getDetail(7L, 11L))
			.thenThrow(new CustomException(ReservationErrorCode.RESERVATION_NOT_FOUND));

		mockMvc.perform(get("/api/v1/reservations/11"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND404"));
	}

	// PATCH /api/v1/reservations/{reservationId}/cancel이 요청 본문 없이 내 예약을 취소하고 환불 대상 여부를 응답하는지 확인한다.
	@Test
	void cancelsReservation() throws Exception {
		when(reservationService.cancel(7L, 11L, null)).thenReturn(new ReservationCancelResponse(11L, false));

		mockMvc.perform(patch("/api/v1/reservations/11/cancel"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("예약을 취소했습니다."))
			.andExpect(jsonPath("$.result.reservationId").value(11))
			.andExpect(jsonPath("$.result.refundable").value(false));
	}

	// 환불 계좌를 보내면 계좌와 함께 취소하는지 확인한다.
	@Test
	void cancelsWithRefundAccount() throws Exception {
		when(reservationService.cancel(7L, 11L, new RefundAccountRequest("국민은행", "12345678901234", "김민지")))
			.thenReturn(new ReservationCancelResponse(11L, true));

		mockMvc.perform(patch("/api/v1/reservations/11/cancel").contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"bankName": "국민은행", "accountNumber": "12345678901234", "accountHolder": "김민지"}
					"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.refundable").value(true));
	}

	// 환불 계좌에 빈 값이나 숫자가 아닌 계좌번호가 있으면 취소하지 않는지 확인한다.
	@ParameterizedTest
	@CsvSource({"'', 12345678901234, 김민지", "국민은행, 123-456, 김민지", "국민은행, 12345678901234, ''"})
	void refusesInvalidRefundAccount(String bankName, String accountNumber, String accountHolder) throws Exception {
		mockMvc.perform(patch("/api/v1/reservations/11/cancel").contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"bankName": "%s", "accountNumber": "%s", "accountHolder": "%s"}
					""".formatted(bankName, accountNumber, accountHolder)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verifyNoInteractions(reservationService);
	}
}
