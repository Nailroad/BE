package nailroad.domain.event.controller;

import java.util.List;
import nailroad.domain.event.dto.EventQueryResponse.Banner;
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

	private final EventService eventService = mock(EventService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new EventController(eventService)).build();

	// GET /api/v1/events가 배너의 이벤트 ID와 이미지를 응답하는지 확인한다.
	@Test
	void getsBanners() throws Exception {
		when(eventService.getBanners()).thenReturn(List.of(new Banner(3L, IMAGE_URL)));

		mockMvc.perform(get("/api/v1/events"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result[0].eventId").value(3))
			.andExpect(jsonPath("$.result[0].imageUrl").value(IMAGE_URL));
	}
}
