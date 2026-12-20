package nailroad.domain.magazine.controller;

import java.util.List;
import nailroad.domain.magazine.dto.MagazineQueryResponse.Detail;
import nailroad.domain.magazine.dto.MagazineQueryResponse.Item;
import nailroad.domain.magazine.dto.MagazineQueryResponse.ListResponse;
import nailroad.domain.magazine.service.MagazineService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MagazineControllerTest {

	private static final String IMAGE_URL = "https://cdn.nailroad.test/magazines/cover.jpg";

	private final MagazineService magazineService = mock(MagazineService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MagazineController(magazineService)).build();

	// GET /api/v1/magazines가 cursor와 size를 전달하고 매거진 목록을 응답하는지 확인한다.
	@Test
	void getsList() throws Exception {
		when(magazineService.getList(9L, 2))
			.thenReturn(new ListResponse(List.of(new Item(3L, "말랑말랑 피치코어", IMAGE_URL)), 2, true, 3L));

		mockMvc.perform(get("/api/v1/magazines").param("cursor", "9").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].magazineId").value(3))
			.andExpect(jsonPath("$.result.items[0].title").value("말랑말랑 피치코어"))
			.andExpect(jsonPath("$.result.items[0].imageUrl").value(IMAGE_URL))
			.andExpect(jsonPath("$.result.hasNext").value(true))
			.andExpect(jsonPath("$.result.nextCursor").value(3));
	}

	// cursor와 size를 보내지 않아도 첫 페이지를 조회하는지 확인한다.
	@Test
	void getsFirstPageWithoutParameters() throws Exception {
		when(magazineService.getList(null, null)).thenReturn(new ListResponse(List.of(), 20, false, null));

		mockMvc.perform(get("/api/v1/magazines"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.size").value(20));
	}

	// GET /api/v1/magazines/{magazineId}가 매거진 상세를 응답하는지 확인한다.
	@Test
	void getsDetail() throws Exception {
		when(magazineService.getDetail(3L))
			.thenReturn(new Detail(3L, "말랑말랑 피치코어", "손끝에 복숭아 한 입", List.of(IMAGE_URL)));

		mockMvc.perform(get("/api/v1/magazines/3"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.title").value("말랑말랑 피치코어"))
			.andExpect(jsonPath("$.result.content").value("손끝에 복숭아 한 입"))
			.andExpect(jsonPath("$.result.imageUrls[0]").value(IMAGE_URL));
	}
}
