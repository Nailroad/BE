package nailroad.domain.event.controller;

import java.time.LocalDate;
import java.util.List;
import nailroad.domain.event.dto.EventQueryResponse.Banner;
import nailroad.domain.event.dto.EventQueryResponse.Detail;
import nailroad.domain.event.service.EventService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EventControllerTest {

	private static final String IMAGE_URL = "https://cdn.nailroad.test/events/banner.jpg";
	private static final String DETAIL_IMAGE_URL = "https://cdn.nailroad.test/events/detail-1.jpg";

	private final EventService eventService = mock(EventService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new EventController(eventService)).build();

	// GET /api/v1/events가 배너의 이벤트 ID, 이미지, 이동할 샵을 응답하는지 확인한다.
	@Test
	void getsBanners() throws Exception {
		when(eventService.getBanners()).thenReturn(List.of(new Banner(3L, IMAGE_URL, 7L)));

		mockMvc.perform(get("/api/v1/events"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result[0].eventId").value(3))
			.andExpect(jsonPath("$.result[0].imageUrl").value(IMAGE_URL))
			.andExpect(jsonPath("$.result[0].shopId").value(7));
	}

	// GET /api/v1/events/{eventId}가 이벤트 상세를 응답하는지 확인한다.
	@Test
	void getsDetail() throws Exception {
		when(eventService.getDetail(3L)).thenReturn(new Detail(3L, "오픈 이벤트", IMAGE_URL, List.of(DETAIL_IMAGE_URL),
			LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 31)));

		mockMvc.perform(get("/api/v1/events/3"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.title").value("오픈 이벤트"))
			.andExpect(jsonPath("$.result.imageUrl").value(IMAGE_URL))
			.andExpect(jsonPath("$.result.detailImageUrls[0]").value(DETAIL_IMAGE_URL))
			.andExpect(jsonPath("$.result.startDate").value("2026-12-20"))
			.andExpect(jsonPath("$.result.endDate").value("2026-12-31"));
	}
}
