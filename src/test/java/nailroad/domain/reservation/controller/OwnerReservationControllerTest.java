package nailroad.domain.reservation.controller;

import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.ListResponse;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.OwnerReservationFilter;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.service.OwnerReservationService;
import nailroad.domain.reservation.service.ReservationService;
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OwnerReservationControllerTest {

	private final OwnerReservationService ownerReservationService = mock(OwnerReservationService.class);
	private final ReservationService reservationService = mock(ReservationService.class);
	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new OwnerReservationController(ownerReservationService, reservationService))
		.setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();
	private final User owner = mock(User.class);

	@BeforeEach
	void authenticate() {
		when(owner.getId()).thenReturn(5L);
		SecurityContextHolder.getContext()
			.setAuthentication(new UsernamePasswordAuthenticationToken(owner, null, List.of()));
	}

	@AfterEach
	void clearAuthentication() {
		SecurityContextHolder.clearContext();
	}

	// GET /api/v1/owner/reservations가 로그인한 사장님의 예약 목록을 상태 필터, 커서(마지막 예약 ID), 크기로 조회하는지 확인한다.
	@Test
	void getsReservationList() throws Exception {
		ListResponse list = new ListResponse(List.of(new ListResponse.Item(11L, ReservationStatus.REQUESTED, "김민지",
			"https://cdn.nailroad.test/estimates/nail.jpg", LocalDateTime.of(2026, 12, 12, 12, 0),
			LocalDateTime.of(2026, 12, 10, 10, 0))), 2, true, 11L, 7);
		when(ownerReservationService.getList(5L, OwnerReservationFilter.REQUESTED, 15L, 2)).thenReturn(list);

		mockMvc.perform(get("/api/v1/owner/reservations").param("status", "REQUESTED").param("cursor", "15")
				.param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].reservationId").value(11))
			.andExpect(jsonPath("$.result.items[0].status").value("REQUESTED"))
			.andExpect(jsonPath("$.result.items[0].customerName").value("김민지"))
			.andExpect(jsonPath("$.result.items[0].startsAt").value("2026-12-12T12:00:00"))
			.andExpect(jsonPath("$.result.hasNext").value(true))
			.andExpect(jsonPath("$.result.nextCursor").value(11))
			.andExpect(jsonPath("$.result.totalCount").value(7));
	}

	// GET /api/v1/owner/reservations/{reservationId}가 로그인한 사장님 기준으로 예약 상세를 조회하는지 확인한다.
	@Test
	void getsReservationDetail() throws Exception {
		when(ownerReservationService.getDetail(5L, 11L)).thenReturn(new DetailResponse(11L,
			ReservationStatus.CANCELLED, "김민지", null, "https://cdn.nailroad.test/estimates/nail.jpg", false, null,
			RemovalType.DIFFERENT_SALON, List.of(RemovalItem.EXTENSION), LocalDateTime.of(2026, 12, 12, 12, 0), "수연", 68_000, 90, "참고사항", null,
			CancelledBy.ADMIN, "샵 사정으로 시술이 어렵습니다."));

		mockMvc.perform(get("/api/v1/owner/reservations/11"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.reservationId").value(11))
			.andExpect(jsonPath("$.result.removalItems[0]").value("EXTENSION"))
			.andExpect(jsonPath("$.result.designerName").value("수연"))
			.andExpect(jsonPath("$.result.price").value(68000))
			.andExpect(jsonPath("$.result.durationMinutes").value(90))
			.andExpect(jsonPath("$.result.cancelledBy").value("ADMIN"))
			.andExpect(jsonPath("$.result.cancelReason").value("샵 사정으로 시술이 어렵습니다."));
	}

	// 내 샵의 예약이 아니면 서비스의 오류 코드를 그대로 응답하는지 확인한다.
	@Test
	void respondsNotFoundForOtherShopReservation() throws Exception {
		when(ownerReservationService.getDetail(5L, 11L))
			.thenThrow(new CustomException(ReservationErrorCode.RESERVATION_NOT_FOUND));

		mockMvc.perform(get("/api/v1/owner/reservations/11"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND404"));
	}

	// PATCH /api/v1/owner/reservations/{reservationId}/approve가 로그인한 사장님 기준으로 예약을 승인하는지 확인한다.
	@Test
	void approvesReservation() throws Exception {
		mockMvc.perform(patch("/api/v1/owner/reservations/11/approve"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("예약을 승인했습니다."));

		verify(reservationService).approve(5L, 11L);
	}

	// 이미 처리된 예약을 승인하면 서비스의 오류 코드를 그대로 응답하는지 확인한다.
	@Test
	void respondsConflictForProcessedReservation() throws Exception {
		doThrow(new CustomException(ReservationErrorCode.INVALID_STATUS))
			.when(reservationService).approve(5L, 11L);

		mockMvc.perform(patch("/api/v1/owner/reservations/11/approve"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("RESERVATION_INVALID_STATUS409"));
	}

	// PATCH /api/v1/owner/reservations/{reservationId}/reject가 거절 사유와 함께 예약을 거절하는지 확인한다.
	@Test
	void rejectsReservationWithReason() throws Exception {
		mockMvc.perform(patch("/api/v1/owner/reservations/11/reject")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"그날은 디자이너 휴무입니다.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("예약을 거절했습니다."));

		verify(reservationService).reject(5L, 11L, "그날은 디자이너 휴무입니다.");
	}

	// 거절 사유는 선택이라 요청 본문 없이도 거절되는지 확인한다.
	@Test
	void rejectsReservationWithoutBody() throws Exception {
		mockMvc.perform(patch("/api/v1/owner/reservations/11/reject"))
			.andExpect(status().isOk());

		verify(reservationService).reject(5L, 11L, null);
	}

	// 거절 사유가 255자를 넘으면 거절하지 않고 잘못된 요청으로 응답하는지 확인한다.
	@Test
	void refusesTooLongRejectReason() throws Exception {
		mockMvc.perform(patch("/api/v1/owner/reservations/11/reject")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"" + "가".repeat(256) + "\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verify(reservationService, never()).reject(anyLong(), anyLong(), any());
	}

	// PATCH /api/v1/owner/reservations/{reservationId}/confirm이 로그인한 사장님 기준으로 예약을 최종 확정하는지 확인한다.
	@Test
	void confirmsReservation() throws Exception {
		mockMvc.perform(patch("/api/v1/owner/reservations/11/confirm"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("예약을 확정했습니다."));

		verify(reservationService).confirm(5L, 11L);
	}

	// 시술 시작 시각이 지난 예약을 확정하면 서비스의 오류 코드를 그대로 응답하는지 확인한다.
	@Test
	void respondsConflictForStartedReservation() throws Exception {
		doThrow(new CustomException(ReservationErrorCode.CONFIRM_EXPIRED))
			.when(reservationService).confirm(5L, 11L);

		mockMvc.perform(patch("/api/v1/owner/reservations/11/confirm"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("RESERVATION_CONFIRM_EXPIRED409"));
	}
}
