package nailroad.domain.admin.controller;

import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.DepositItem;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.Payment;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.RefundItem;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ReservationDetail;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ReservationItem;
import nailroad.domain.admin.enums.AdminReservationTab;
import nailroad.domain.admin.service.AdminReservationService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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

	// GET /api/v1/admin/reservations/deposits가 예약금 목록을 입금 확인과 송금에 필요한 정보와 함께 응답하는지 확인한다.
	@Test
	void getsDepositList() throws Exception {
		when(adminReservationService.getDepositList()).thenReturn(List.of(new DepositItem(11L, "김민지", "손샘물", false,
			"국민은행", "12345678901234", "김사장", LocalDateTime.of(2026, 12, 13, 14, 0), 20_000,
			LocalDateTime.of(2026, 12, 12, 16, 0), 100, 19_900, LocalDateTime.of(2026, 12, 12, 15, 0))));

		mockMvc.perform(get("/api/v1/admin/reservations/deposits"))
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

	// PATCH /api/v1/admin/reservations/{reservationId}/cancel이 취소 사유와 함께 예약을 취소하는지 확인한다.
	@Test
	void cancelsWithReason() throws Exception {
		mockMvc.perform(patch("/api/v1/admin/reservations/11/cancel")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"샵 사정으로 시술이 어렵습니다.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("예약을 취소했습니다."));

		verify(reservationService).cancelByAdmin(11L, "샵 사정으로 시술이 어렵습니다.");
	}

	// 취소 사유는 선택이라 요청 본문 없이도 취소되는지 확인한다.
	@Test
	void cancelsWithoutBody() throws Exception {
		mockMvc.perform(patch("/api/v1/admin/reservations/11/cancel"))
			.andExpect(status().isOk());

		verify(reservationService).cancelByAdmin(11L, null);
	}

	// 취소 사유가 100자를 넘으면 취소하지 않고 잘못된 요청으로 응답하는지 확인한다.
	@Test
	void refusesTooLongCancelReason() throws Exception {
		mockMvc.perform(patch("/api/v1/admin/reservations/11/cancel")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"" + "가".repeat(101) + "\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verify(reservationService, never()).cancelByAdmin(anyLong(), any());
	}

	// GET /api/v1/admin/reservations/refunds가 환불 목록을 송금에 필요한 정보와 함께 응답하는지 확인한다.
	@Test
	void getsRefundList() throws Exception {
		when(adminReservationService.getRefundList()).thenReturn(List.of(new RefundItem(11L, "김민지", "010-1234-5678",
			"손샘물", true, LocalDateTime.of(2026, 12, 20, 13, 0), LocalDateTime.of(2026, 12, 12, 14, 0), "고객 개인 사정",
			"시술 2일 전까지 취소", true, 20_000, "국민은행", "12345678901234", "김민지", null)));

		mockMvc.perform(get("/api/v1/admin/reservations/refunds"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result[0].reservationId").value(11))
			.andExpect(jsonPath("$.result[0].customerPhone").value("010-1234-5678"))
			.andExpect(jsonPath("$.result[0].depositVerified").value(true))
			.andExpect(jsonPath("$.result[0].refundPrice").value(20000))
			.andExpect(jsonPath("$.result[0].accountNumber").value("12345678901234"))
			.andExpect(jsonPath("$.result[0].refundedAt").value(nullValue()));
	}

	// PATCH /api/v1/admin/reservations/{reservationId}/refund-complete가 환불을 완료 처리하는지 확인한다.
	@Test
	void completesRefund() throws Exception {
		mockMvc.perform(patch("/api/v1/admin/reservations/11/refund-complete"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("환불을 완료 처리했습니다."));

		verify(reservationService).completeRefund(11L);
	}

	// GET /api/v1/admin/reservations가 탭, cursor, size를 넘기고 예약 내역 목록을 응답하는지 확인한다.
	@Test
	void getsReservationList() throws Exception {
		when(adminReservationService.getList(AdminReservationTab.CONFIRM_PENDING, 30L, 2)).thenReturn(new ListResponse(
			List.of(new ReservationItem(21L, "김민지", "손샘물", LocalDateTime.of(2026, 12, 12, 12, 0), 68_000,
				ReservationStatus.DEPOSIT_PENDING)), 2, true, 21L));

		mockMvc.perform(get("/api/v1/admin/reservations").param("status", "CONFIRM_PENDING").param("cursor", "30")
				.param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].reservationId").value(21))
			.andExpect(jsonPath("$.result.items[0].customerName").value("김민지"))
			.andExpect(jsonPath("$.result.items[0].shopName").value("손샘물"))
			.andExpect(jsonPath("$.result.items[0].startsAt").value("2026-12-12T12:00:00"))
			.andExpect(jsonPath("$.result.items[0].price").value(68_000))
			.andExpect(jsonPath("$.result.items[0].status").value("DEPOSIT_PENDING"))
			.andExpect(jsonPath("$.result.hasNext").value(true))
			.andExpect(jsonPath("$.result.nextCursor").value(21));
	}

	// 없는 탭을 보내면 조회하지 않고 400을 응답하는지 확인한다.
	@Test
	void refusesUnknownTab() throws Exception {
		mockMvc.perform(get("/api/v1/admin/reservations").param("status", "NOPE"))
			.andExpect(status().isBadRequest());

		verifyNoInteractions(adminReservationService);
	}

	// GET /api/v1/admin/reservations/{reservationId}가 예약 내역 상세를 응답하는지 확인한다.
	@Test
	void getsReservationDetail() throws Exception {
		when(adminReservationService.getDetail(21L)).thenReturn(new ReservationDetail(21L, ReservationStatus.CANCELLED,
			"김민지", "01012345678", "손샘물", "02-123-4567", "수연", LocalDateTime.of(2026, 12, 12, 12, 0), 68_000, 90,
			7L, new Payment(LocalDateTime.of(2026, 12, 10, 15, 0), 100, 19_900, LocalDateTime.of(2026, 12, 10, 15, 0)),
			CancelledBy.ADMIN, "운영 사정", null));

		mockMvc.perform(get("/api/v1/admin/reservations/21"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.reservationId").value(21))
			.andExpect(jsonPath("$.result.customerPhone").value("01012345678"))
			.andExpect(jsonPath("$.result.shopPhone").value("02-123-4567"))
			.andExpect(jsonPath("$.result.designerName").value("수연"))
			.andExpect(jsonPath("$.result.estimateId").value(7))
			.andExpect(jsonPath("$.result.payment.paymentPrice").value(19_900))
			.andExpect(jsonPath("$.result.cancelledBy").value("ADMIN"))
			.andExpect(jsonPath("$.result.cancelReason").value("운영 사정"));
	}
}
