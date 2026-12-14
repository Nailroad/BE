package nailroad.domain.reservation.controller;

import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.ListResponse;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.service.OwnerReservationService;
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OwnerReservationControllerTest {

	private final OwnerReservationService ownerReservationService = mock(OwnerReservationService.class);
	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new OwnerReservationController(ownerReservationService))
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

	// GET /api/v1/owner/reservations가 로그인한 사장님의 예약 목록을 커서와 크기로 조회하는지 확인한다.
	@Test
	void getsReservationList() throws Exception {
		ListResponse list = new ListResponse(List.of(new ListResponse.Item(11L, ReservationStatus.REQUESTED, "김민지",
			"https://cdn.nailroad.test/estimates/nail.jpg", LocalDateTime.of(2026, 12, 12, 12, 0),
			LocalDateTime.of(2026, 12, 10, 10, 0))), 2, true, "next-cursor");
		when(ownerReservationService.getList(5L, "cursor", 2)).thenReturn(list);

		mockMvc.perform(get("/api/v1/owner/reservations").param("cursor", "cursor").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].reservationId").value(11))
			.andExpect(jsonPath("$.result.items[0].status").value("REQUESTED"))
			.andExpect(jsonPath("$.result.items[0].customerName").value("김민지"))
			.andExpect(jsonPath("$.result.items[0].startsAt").value("2026-12-12T12:00:00"))
			.andExpect(jsonPath("$.result.hasNext").value(true))
			.andExpect(jsonPath("$.result.nextCursor").value("next-cursor"));
	}

	// GET /api/v1/owner/reservations/{reservationId}가 로그인한 사장님 기준으로 예약 상세를 조회하는지 확인한다.
	@Test
	void getsReservationDetail() throws Exception {
		when(ownerReservationService.getDetail(5L, 11L)).thenReturn(new DetailResponse(11L,
			ReservationStatus.REQUESTED, "김민지", "https://cdn.nailroad.test/estimates/nail.jpg", false,
			RemovalType.DIFFERENT_SALON, LocalDateTime.of(2026, 12, 12, 12, 0), "수연", 68_000, 90, "참고사항"));

		mockMvc.perform(get("/api/v1/owner/reservations/11"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.reservationId").value(11))
			.andExpect(jsonPath("$.result.designerName").value("수연"))
			.andExpect(jsonPath("$.result.price").value(68000))
			.andExpect(jsonPath("$.result.durationMinutes").value(90));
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
}
