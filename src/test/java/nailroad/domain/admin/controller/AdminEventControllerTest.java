package nailroad.domain.admin.controller;

import java.time.LocalDate;
import java.util.List;
import nailroad.domain.admin.dto.AdminEventQueryResponse.Item;
import nailroad.domain.admin.dto.AdminEventQueryResponse.ListResponse;
import nailroad.domain.admin.service.AdminEventService;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminEventControllerTest {

	private static final String IMAGE_KEY = "events/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg";

	private final AdminEventService adminEventService = mock(AdminEventService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AdminEventController(adminEventService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	// GET /api/v1/admin/events가 공개 여부로 거른 배너 목록과 개수를 응답하는지 확인한다.
	@Test
	void getsList() throws Exception {
		when(adminEventService.getList(true)).thenReturn(new ListResponse(1, List.of(new Item(3L, "오픈 이벤트",
			"첫 예약 혜택", IMAGE_KEY, "https://cdn.nailroad.test/" + IMAGE_KEY, LocalDate.of(2026, 12, 20),
			LocalDate.of(2026, 12, 31), 1, true))));

		mockMvc.perform(get("/api/v1/admin/events").param("visible", "true"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.totalCount").value(1))
			.andExpect(jsonPath("$.result.events[0].eventId").value(3))
			.andExpect(jsonPath("$.result.events[0].imageKey").value(IMAGE_KEY))
			.andExpect(jsonPath("$.result.events[0].startDate").value("2026-12-20"))
			.andExpect(jsonPath("$.result.events[0].visible").value(true));
	}

	// 공개 여부를 보내지 않으면 전체를 조회하는지 확인한다.
	@Test
	void getsAllWithoutFilter() throws Exception {
		when(adminEventService.getList(null)).thenReturn(new ListResponse(0, List.of()));

		mockMvc.perform(get("/api/v1/admin/events"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.totalCount").value(0));
	}
}
