package nailroad.domain.admin.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.AnswerStatus;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.Detail;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.ShopAnswer;
import nailroad.domain.admin.service.AdminEstimateService;
import nailroad.domain.estimate.enums.CustomerEstimateFilter;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AdminEstimateControllerTest {

	private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 1, 12, 0);

	private final AdminEstimateService adminEstimateService = mock(AdminEstimateService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AdminEstimateController(adminEstimateService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	// GET /api/v1/admin/estimates가 상태 탭, cursor, size를 넘기고 견적 내역 목록을 응답하는지 확인한다.
	@Test
	void getsList() throws Exception {
		when(adminEstimateService.getList(CustomerEstimateFilter.ARRIVED, 30L, 2)).thenReturn(new ListResponse(
			List.of(new Item(21L, "김민지", CREATED_AT, CustomerEstimateStatus.ARRIVED, 3, 5)), 2, true, 21L));

		mockMvc.perform(get("/api/v1/admin/estimates").param("status", "ARRIVED").param("cursor", "30")
				.param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].estimateId").value(21))
			.andExpect(jsonPath("$.result.items[0].customerName").value("김민지"))
			.andExpect(jsonPath("$.result.items[0].createdAt").value("2026-12-01T12:00:00"))
			.andExpect(jsonPath("$.result.items[0].status").value("ARRIVED"))
			.andExpect(jsonPath("$.result.items[0].answeredShopCount").value(3))
			.andExpect(jsonPath("$.result.items[0].requestedShopCount").value(5))
			.andExpect(jsonPath("$.result.hasNext").value(true))
			.andExpect(jsonPath("$.result.nextCursor").value(21));
	}

	// 없는 상태 탭을 보내면 조회하지 않고 400을 응답하는지 확인한다.
	@Test
	void refusesUnknownStatus() throws Exception {
		mockMvc.perform(get("/api/v1/admin/estimates").param("status", "NOPE"))
			.andExpect(status().isBadRequest());

		verifyNoInteractions(adminEstimateService);
	}

	// GET /api/v1/admin/estimates/{estimateId}가 견적 내역 상세와 샵별 응답 현황을 응답하는지 확인한다.
	@Test
	void getsDetail() throws Exception {
		when(adminEstimateService.getDetail(21L)).thenReturn(new Detail(21L, CustomerEstimateStatus.REQUESTED,
			"https://cdn.example.com/estimates/21.jpg", "김민지", CREATED_AT, "서대문구", true, 3, RemovalType.SAME_SALON,
			List.of(RemovalItem.GEL),
			List.of(LocalDate.of(2026, 12, 3)), List.of(new ShopAnswer("네일로드", AnswerStatus.ANSWERED, 68000, 90))));

		mockMvc.perform(get("/api/v1/admin/estimates/21"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.estimateId").value(21))
			.andExpect(jsonPath("$.result.region").value("서대문구"))
			.andExpect(jsonPath("$.result.extensionRequired").value(true))
			.andExpect(jsonPath("$.result.extensionCount").value(3))
			.andExpect(jsonPath("$.result.removalType").value("SAME_SALON"))
			.andExpect(jsonPath("$.result.removalItems[0]").value("GEL"))
			.andExpect(jsonPath("$.result.preferredDates[0]").value("2026-12-03"))
			.andExpect(jsonPath("$.result.shops[0].shopName").value("네일로드"))
			.andExpect(jsonPath("$.result.shops[0].status").value("ANSWERED"))
			.andExpect(jsonPath("$.result.shops[0].price").value(68000))
			.andExpect(jsonPath("$.result.shops[0].durationTimes").value(90));
	}
}
