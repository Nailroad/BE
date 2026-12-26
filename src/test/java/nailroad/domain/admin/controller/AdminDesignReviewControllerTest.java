package nailroad.domain.admin.controller;

import java.util.List;
import nailroad.domain.admin.dto.request.DesignReviewRequest;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ReviewItem;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ReviewListResponse;
import nailroad.domain.admin.service.AdminDesignService;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminDesignReviewControllerTest {

	private final AdminDesignService adminDesignService = mock(AdminDesignService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AdminDesignReviewController(adminDesignService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	// GET /api/v1/admin/designs가 탭, cursor, size를 넘기고 탭별 개수와 디자인의 태그를 응답하는지 확인한다.
	@Test
	void getsReviewList() throws Exception {
		when(adminDesignService.getReviewList(true, 50L, 1)).thenReturn(new ReviewListResponse(24, 128, List.of(
			new ReviewItem(41L, "오늘네일", "https://cdn.nailroad.test/designs/17/a.jpg", 1080, 1350,
				List.of(new FilterItem("SYRUP", "시럽")), List.of(), List.of(), List.of())), 1, true, 41L));

		mockMvc.perform(get("/api/v1/admin/designs").param("reviewed", "true").param("cursor", "50").param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.pendingCount").value(24))
			.andExpect(jsonPath("$.result.reviewedCount").value(128))
			.andExpect(jsonPath("$.result.items[0].designId").value(41))
			.andExpect(jsonPath("$.result.items[0].shopName").value("오늘네일"))
			.andExpect(jsonPath("$.result.items[0].styles[0].code").value("SYRUP"))
			.andExpect(jsonPath("$.result.nextCursor").value(41));
	}

	// 탭을 보내지 않으면 검수 대기를 조회하는지 확인한다.
	@Test
	void getsPendingByDefault() throws Exception {
		mockMvc.perform(get("/api/v1/admin/designs")).andExpect(status().isOk());

		verify(adminDesignService).getReviewList(false, null, null);
	}

	// PUT /api/v1/admin/designs/{designId}/review가 고른 태그를 모두 넘기는지 확인한다.
	@Test
	void savesReview() throws Exception {
		mockMvc.perform(put("/api/v1/admin/designs/41/review").contentType(MediaType.APPLICATION_JSON).content("""
				{"styles": ["SYRUP", "FRENCH"], "shapes": ["OVAL"], "colors": ["PINK"], "hashtags": ["KNIT_NAIL"]}
				"""))
			.andExpect(status().isOk());

		verify(adminDesignService).review(41L, new DesignReviewRequest(
			List.of("SYRUP", "FRENCH"), List.of("OVAL"), List.of("PINK"), List.of("KNIT_NAIL")));
	}

	// 태그가 빠진 종류가 있거나 메인 컬러가 1개가 아니면 저장하지 않고 400을 응답하는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {
		"{\"styles\": [], \"shapes\": [\"OVAL\"], \"colors\": [\"PINK\"], \"hashtags\": [\"KNIT_NAIL\"]}",
		"{\"styles\": [\"SYRUP\"], \"shapes\": [\"OVAL\"], \"colors\": [\"PINK\"]}",
		"{\"styles\": [\"SYRUP\"], \"shapes\": [\"OVAL\"], \"colors\": [], \"hashtags\": [\"KNIT_NAIL\"]}",
		"{\"styles\": [\"SYRUP\"], \"shapes\": [\"OVAL\"], \"colors\": [\"PINK\", \"RED\"], \"hashtags\": [\"KNIT_NAIL\"]}"
	})
	void refusesMissingTagsOrSeveralColors(String body) throws Exception {
		mockMvc.perform(put("/api/v1/admin/designs/41/review").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest());

		verifyNoInteractions(adminDesignService);
	}
}
