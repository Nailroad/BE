package nailroad.domain.admin.controller;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import nailroad.domain.admin.dto.request.MagazineCreateRequest;
import nailroad.domain.admin.dto.request.MagazineUpdateRequest;
import nailroad.domain.admin.dto.response.AdminMagazineQueryResponse.Image;
import nailroad.domain.admin.dto.response.AdminMagazineQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminMagazineQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.MagazineCreateResponse;
import nailroad.domain.admin.service.AdminMagazineService;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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

class AdminMagazineControllerTest {

	private static final String IMAGE_KEY = "magazines/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg";
	private static final String BODY = """
		{"title": "말랑말랑 피치코어", "content": "손끝에 복숭아 한 입", "imageKeys": ["%s"]}
		""".formatted(IMAGE_KEY);

	private final AdminMagazineService adminMagazineService = mock(AdminMagazineService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AdminMagazineController(adminMagazineService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	// GET /api/v1/admin/magazines가 전체 개수와 매거진 목록을 응답하는지 확인한다.
	@Test
	void getsList() throws Exception {
		when(adminMagazineService.getList()).thenReturn(new ListResponse(1, List.of(new Item(3L, "말랑말랑 피치코어",
			"손끝에 복숭아 한 입", List.of(new Image(IMAGE_KEY, "https://cdn.nailroad.test/" + IMAGE_KEY)), true,
			LocalDateTime.of(2026, 12, 27, 10, 0)))));

		mockMvc.perform(get("/api/v1/admin/magazines"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.totalCount").value(1))
			.andExpect(jsonPath("$.result.magazines[0].magazineId").value(3))
			.andExpect(jsonPath("$.result.magazines[0].images[0].imageKey").value(IMAGE_KEY))
			.andExpect(jsonPath("$.result.magazines[0].images[0].imageUrl")
				.value("https://cdn.nailroad.test/" + IMAGE_KEY))
			.andExpect(jsonPath("$.result.magazines[0].visible").value(true));
	}

	// POST /api/v1/admin/magazines가 매거진을 등록하고 ID를 응답하는지 확인한다.
	@Test
	void creates() throws Exception {
		when(adminMagazineService.create(
			new MagazineCreateRequest("말랑말랑 피치코어", "손끝에 복숭아 한 입", List.of(IMAGE_KEY))))
			.thenReturn(new MagazineCreateResponse(3L));

		mockMvc.perform(post("/api/v1/admin/magazines").contentType(MediaType.APPLICATION_JSON).content(BODY))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.result.magazineId").value(3));
	}

	// PATCH /api/v1/admin/magazines/{magazineId}가 어느 항목이든 하나만 보내도 매거진을 수정하는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {
		"\"title\": \"새 제목\"",
		"\"content\": \"새 내용\"",
		"\"imageKeys\": [\"" + IMAGE_KEY + "\"]",
		"\"visible\": false"
	})
	void updates(String field) throws Exception {
		mockMvc.perform(patch("/api/v1/admin/magazines/3").contentType(MediaType.APPLICATION_JSON)
				.content("{" + field + "}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("매거진을 수정했습니다."));

		verify(adminMagazineService).update(eq(3L), any(MagazineUpdateRequest.class));
	}

	// DELETE /api/v1/admin/magazines/{magazineId}가 매거진을 삭제하는지 확인한다.
	@Test
	void deletes() throws Exception {
		mockMvc.perform(delete("/api/v1/admin/magazines/3"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("매거진을 삭제했습니다."));

		verify(adminMagazineService).delete(3L);
	}

	// 빈 값, 빠진 값, 빈 이미지 목록, 다른 용도의 이미지 키는 등록하지 않는지 확인한다.
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
		"\"title\": \"말랑말랑 피치코어\" | \"title\": \" \"",
		"\"content\": \"손끝에 복숭아 한 입\" | \"content\": null",
		"[\"" + IMAGE_KEY + "\"] | []",
		"[\"" + IMAGE_KEY + "\"] | [null]",
		"\"magazines/ | \"events/"
	})
	void refusesInvalidCreate(String valid, String invalid) throws Exception {
		assertRefused(post("/api/v1/admin/magazines"), BODY.replace(valid, invalid));
	}

	// 수정할 항목이 없거나, 빈 값, 빈 이미지 목록, 다른 용도의 이미지 키를 보내면 수정하지 않는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {
		"{}",
		"{\"title\": \" \"}",
		"{\"content\": \"\"}",
		"{\"imageKeys\": []}",
		"{\"imageKeys\": [null]}",
		"{\"imageKeys\": [\"events/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg\"]}"
	})
	void refusesInvalidUpdate(String body) throws Exception {
		assertRefused(patch("/api/v1/admin/magazines/3"), body);
	}

	// 이미지는 10장까지만 등록하고 수정할 수 있는지 확인한다.
	@Test
	void refusesTooManyImages() throws Exception {
		String keys = String.join(", ", Collections.nCopies(11, "\"" + IMAGE_KEY + "\""));

		assertRefused(post("/api/v1/admin/magazines"), BODY.replace("\"" + IMAGE_KEY + "\"", keys));
		assertRefused(patch("/api/v1/admin/magazines/3"), "{\"imageKeys\": [" + keys + "]}");
	}

	private void assertRefused(MockHttpServletRequestBuilder request, String body) throws Exception {
		mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verifyNoInteractions(adminMagazineService);
	}
}
