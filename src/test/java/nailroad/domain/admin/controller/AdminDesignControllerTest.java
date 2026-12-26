package nailroad.domain.admin.controller;

import java.util.List;
import nailroad.domain.design.dto.request.DesignRegistrationRequest;
import nailroad.domain.design.dto.response.DesignRegistrationResponse;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.service.DesignRegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminDesignControllerTest {

	private static final String IMAGE_KEY = "designs/17/2b1f7a0e-3c4d-4e5f-8a9b-0c1d2e3f4a5b.jpg";

	private final DesignRegistrationService designRegistrationService = mock(DesignRegistrationService.class);
	private final MockMvc mockMvc =
		MockMvcBuilders.standaloneSetup(new AdminDesignController(designRegistrationService)).build();

	// POST /api/v1/admin/shops/{shopId}/designs가 샵 대신 디자인을 등록하고 AI가 고른 필터까지 응답하는지 확인한다.
	@Test
	void registersDesign() throws Exception {
		when(designRegistrationService.registerByAdmin(17L, new DesignRegistrationRequest(null, IMAGE_KEY, 1080, 1350)))
			.thenReturn(new DesignRegistrationResponse(41L, 17L, null, "https://cdn.nailroad.test/" + IMAGE_KEY, 1080,
				1350, List.of(new FilterItem("SYRUP", "시럽")), List.of(), List.of(), List.of()));

		mockMvc.perform(post("/api/v1/admin/shops/17/designs").contentType(MediaType.APPLICATION_JSON)
				.content("{\"imageKey\": \"" + IMAGE_KEY + "\", \"imageWidth\": 1080, \"imageHeight\": 1350}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.result.designId").value(41))
			.andExpect(jsonPath("$.result.styles[0].code").value("SYRUP"));
	}
}
