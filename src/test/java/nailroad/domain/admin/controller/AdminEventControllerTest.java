package nailroad.domain.admin.controller;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import nailroad.domain.admin.dto.request.EventCreateRequest;
import nailroad.domain.admin.dto.request.EventUpdateRequest;
import nailroad.domain.admin.dto.response.AdminEventQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminEventQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminImage;
import nailroad.domain.admin.dto.response.EventCreateResponse;
import nailroad.domain.admin.service.AdminEventService;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminEventControllerTest {

	private static final String IMAGE_KEY = "events/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg";
	private static final String DETAIL_KEY = "events/22222222-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg";
	private static final String BODY = """
		{"title": "오픈 이벤트", "imageKey": "%s", "detailImageKeys": ["%s"],
		 "startDate": "2026-12-20", "endDate": "2026-12-20", "displayOrder": 0, "visible": true, "shopId": 7}
		""".formatted(IMAGE_KEY, DETAIL_KEY);
	private static final EventCreateRequest REQUEST = new EventCreateRequest("오픈 이벤트", IMAGE_KEY,
		List.of(DETAIL_KEY), LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20), 0, true, 7L);

	private final AdminEventService adminEventService = mock(AdminEventService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AdminEventController(adminEventService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	// GET /api/v1/admin/events가 공개 여부로 거른 배너 목록과 개수를 응답하는지 확인한다.
	@Test
	void getsList() throws Exception {
		when(adminEventService.getList(true)).thenReturn(new ListResponse(1, List.of(new Item(3L, "오픈 이벤트",
			"https://cdn.nailroad.test/" + IMAGE_KEY,
			List.of(new AdminImage(DETAIL_KEY, "https://cdn.nailroad.test/" + DETAIL_KEY)), LocalDate.of(2026, 12, 20),
			LocalDate.of(2026, 12, 31), 1, true, 7L))));

		mockMvc.perform(get("/api/v1/admin/events").param("visible", "true"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.totalCount").value(1))
			.andExpect(jsonPath("$.result.events[0].eventId").value(3))
			.andExpect(jsonPath("$.result.events[0].imageUrl").value("https://cdn.nailroad.test/" + IMAGE_KEY))
			.andExpect(jsonPath("$.result.events[0].detailImages[0].imageKey").value(DETAIL_KEY))
			.andExpect(jsonPath("$.result.events[0].detailImages[0].imageUrl")
				.value("https://cdn.nailroad.test/" + DETAIL_KEY))
			.andExpect(jsonPath("$.result.events[0].startDate").value("2026-12-20"))
			.andExpect(jsonPath("$.result.events[0].visible").value(true))
			.andExpect(jsonPath("$.result.events[0].shopId").value(7));
	}

	// 공개 여부를 보내지 않으면 전체를 조회하는지 확인한다.
	@Test
	void getsAllWithoutFilter() throws Exception {
		when(adminEventService.getList(null)).thenReturn(new ListResponse(0, List.of()));

		mockMvc.perform(get("/api/v1/admin/events"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.totalCount").value(0));
	}

	// POST /api/v1/admin/events가 배너를 등록하고 ID를 응답하는지 확인한다.
	@Test
	void creates() throws Exception {
		when(adminEventService.create(REQUEST)).thenReturn(new EventCreateResponse(3L));

		mockMvc.perform(post("/api/v1/admin/events").contentType(MediaType.APPLICATION_JSON).content(BODY))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.result.eventId").value(3));
	}

	// PATCH /api/v1/admin/events/{eventId}가 어느 항목이든 하나만 보내도 배너를 수정하는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {
		"\"title\": \"새 제목\"",
		"\"detailImageKeys\": [\"" + DETAIL_KEY + "\"]",
		"\"imageKey\": \"" + IMAGE_KEY + "\"",
		"\"startDate\": \"2026-12-21\"",
		"\"endDate\": \"2026-12-31\"",
		"\"displayOrder\": 0",
		"\"visible\": false",
		"\"shopId\": 0"
	})
	void updates(String field) throws Exception {
		mockMvc.perform(patch("/api/v1/admin/events/3").contentType(MediaType.APPLICATION_JSON)
				.content("{" + field + "}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("배너를 수정했습니다."));

		verify(adminEventService).update(eq(3L), any(EventUpdateRequest.class));
	}

	// DELETE /api/v1/admin/events/{eventId}가 배너를 삭제하는지 확인한다.
	@Test
	void deletes() throws Exception {
		mockMvc.perform(delete("/api/v1/admin/events/3"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("배너를 삭제했습니다."));

		verify(adminEventService).delete(3L);
	}

	// 빈 값, 빠진 값, 다른 용도의 이미지 키, 음수 순서, 잘못된 샵 ID는 등록하지 않는지 확인한다.
	// 상세 이미지는 빈 목록, 목록 안의 null, 다른 용도의 이미지 키를 막는다.
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
		"\"title\": \"오픈 이벤트\" | \"title\": \" \"",
		"[\"" + DETAIL_KEY + "\"] | []",
		"[\"" + DETAIL_KEY + "\"] | [null]",
		"[\"events/ | [\"designs/",
		"\"events/ | \"designs/",
		"\"startDate\": \"2026-12-20\" | \"startDate\": null",
		"\"displayOrder\": 0 | \"displayOrder\": -1",
		"\"visible\": true | \"visible\": null",
		"\"shopId\": 7 | \"shopId\": 0"
	})
	void refusesInvalidCreate(String valid, String invalid) throws Exception {
		String body = BODY.replace(valid, invalid);

		mockMvc.perform(post("/api/v1/admin/events").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verifyNoInteractions(adminEventService);
	}

	// 수정할 항목이 없거나, 빈 값, 다른 용도의 이미지 키, 음수 순서나 샵 ID를 보내면 수정하지 않는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {
		"{}",
		"{\"title\": \" \"}",
		"{\"detailImageKeys\": []}",
		"{\"detailImageKeys\": [\"designs/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg\"]}",
		"{\"imageKey\": \"designs/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg\"}",
		"{\"displayOrder\": -1}",
		"{\"shopId\": -1}"
	})
	void refusesInvalidUpdate(String body) throws Exception {
		mockMvc.perform(patch("/api/v1/admin/events/3").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verifyNoInteractions(adminEventService);
	}

	// 상세 이미지는 10장까지만 등록하고 수정할 수 있는지 확인한다.
	@Test
	void refusesTooManyDetailImages() throws Exception {
		String keys = String.join(", ", Collections.nCopies(11, "\"" + DETAIL_KEY + "\""));

		mockMvc.perform(post("/api/v1/admin/events").contentType(MediaType.APPLICATION_JSON)
				.content(BODY.replace("\"" + DETAIL_KEY + "\"", keys)))
			.andExpect(status().isBadRequest());
		mockMvc.perform(patch("/api/v1/admin/events/3").contentType(MediaType.APPLICATION_JSON)
				.content("{\"detailImageKeys\": [" + keys + "]}"))
			.andExpect(status().isBadRequest());

		verifyNoInteractions(adminEventService);
	}
}
