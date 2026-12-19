package nailroad.domain.admin.controller;

import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.admin.dto.AdminReservationQueryResponse.DepositItem;
import nailroad.domain.admin.service.AdminReservationService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminReservationControllerTest {

	private final AdminReservationService adminReservationService = mock(AdminReservationService.class);
	private final ReservationService reservationService = mock(ReservationService.class);
	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new AdminReservationController(adminReservationService, reservationService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	// GET /api/v1/admin/reservations가 예약금 목록을 입금 확인과 송금에 필요한 정보와 함께 응답하는지 확인한다.
	@Test
	void getsDepositList() throws Exception {
		when(adminReservationService.getDepositList()).thenReturn(List.of(new DepositItem(11L, "김민지", "손샘물", false,
			"국민은행", "12345678901234", "김사장", LocalDateTime.of(2026, 12, 13, 14, 0), 20_000,
			LocalDateTime.of(2026, 12, 12, 16, 0), 100, 19_900, LocalDateTime.of(2026, 12, 12, 15, 0))));

		mockMvc.perform(get("/api/v1/admin/reservations"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result[0].reservationId").value(11))
			.andExpect(jsonPath("$.result[0].customerName").value("김민지"))
			.andExpect(jsonPath("$.result[0].shopName").value("손샘물"))
			.andExpect(jsonPath("$.result[0].earlyPartner").value(false))
			.andExpect(jsonPath("$.result[0].bankName").value("국민은행"))
			.andExpect(jsonPath("$.result[0].accountNumber").value("12345678901234"))
			.andExpect(jsonPath("$.result[0].accountHolder").value("김사장"))
			.andExpect(jsonPath("$.result[0].startsAt").value("2026-12-13T14:00:00"))
			.andExpect(jsonPath("$.result[0].depositPrice").value(20000))
			.andExpect(jsonPath("$.result[0].depositDueAt").value("2026-12-12T16:00:00"))
			.andExpect(jsonPath("$.result[0].feePrice").value(100))
			.andExpect(jsonPath("$.result[0].paymentPrice").value(19900))
			.andExpect(jsonPath("$.result[0].paidAt").value("2026-12-12T15:00:00"));
	}

	// PATCH /api/v1/admin/reservations/{reservationId}/deposit-confirm이 예약금 입금을 확인하는지 확인한다.
	@Test
	void confirmsDeposit() throws Exception {
		mockMvc.perform(patch("/api/v1/admin/reservations/11/deposit-confirm"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("예약금 입금을 확인했습니다."));

		verify(reservationService).confirmDeposit(11L);
	}

	// 입금 기한이 지난 예약이면 서비스의 오류 코드를 그대로 응답하는지 확인한다.
	@Test
	void respondsConflictForExpiredDeposit() throws Exception {
		doThrow(new CustomException(ReservationErrorCode.DEPOSIT_EXPIRED))
			.when(reservationService).confirmDeposit(11L);

		mockMvc.perform(patch("/api/v1/admin/reservations/11/deposit-confirm"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("RESERVATION_DEPOSIT_EXPIRED409"));
	}
}
