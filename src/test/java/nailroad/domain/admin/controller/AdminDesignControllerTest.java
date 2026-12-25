package nailroad.domain.admin.controller;

import java.util.List;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ListResponse;
import nailroad.domain.admin.service.AdminDesignService;
import nailroad.domain.design.dto.request.DesignRegistrationRequest;
import nailroad.domain.design.dto.response.DesignRegistrationResponse;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.service.DesignRegistrationService;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminDesignControllerTest {

	private static final String IMAGE_KEY = "designs/17/2b1f7a0e-3c4d-4e5f-8a9b-0c1d2e3f4a5b.jpg";

	private final DesignRegistrationService designRegistrationService = mock(DesignRegistrationService.class);
	private final AdminDesignService adminDesignService = mock(AdminDesignService.class);
	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new AdminDesignController(designRegistrationService, adminDesignService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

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

	// GET /api/v1/admin/shops/{shopId}/designs가 등록 개수와 디자인별 공개 여부를 응답하는지 확인한다.
	@Test
	void getsDesigns() throws Exception {
		when(adminDesignService.getList(17L)).thenReturn(new ListResponse(1, List.of(
			new Item(41L, null, "https://cdn.nailroad.test/" + IMAGE_KEY, 1080, 1350, false))));

		mockMvc.perform(get("/api/v1/admin/shops/17/designs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.totalCount").value(1))
			.andExpect(jsonPath("$.result.designs[0].designId").value(41))
			.andExpect(jsonPath("$.result.designs[0].visible").value(false));
	}

	// PATCH와 DELETE가 샵 ID와 디자인 ID를 넘기고, 공개 여부가 없으면 거부하는지 확인한다.
	@Test
	void changesVisibilityAndDeletes() throws Exception {
		String path = "/api/v1/admin/shops/17/designs/41";

		mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content("{\"visible\": false}"))
			.andExpect(status().isOk());
		mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest());
		mockMvc.perform(delete(path)).andExpect(status().isOk());

		verify(adminDesignService).changeVisibility(17L, 41L, false);
		verify(adminDesignService).delete(17L, 41L);
		verifyNoMoreInteractions(adminDesignService);
	}
}
