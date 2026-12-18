package nailroad.domain.admin.controller;

import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.admin.dto.AdminShopQueryResponse.Detail;
import nailroad.domain.admin.dto.AdminShopQueryResponse.Item;
import nailroad.domain.admin.dto.AdminShopQueryResponse.ListResponse;
import nailroad.domain.admin.service.AdminShopService;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminShopControllerTest {

	private final AdminShopService adminShopService = mock(AdminShopService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AdminShopController(adminShopService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	// GET /api/v1/admin/shops가 승인 상태 필터를 넘기고, 전체 건수와 입점 신청 카드 정보를 응답하는지 확인한다.
	@Test
	void getsApplicationList() throws Exception {
		when(adminShopService.getList(ShopApprovalStatus.PENDING)).thenReturn(new ListResponse(1, List.of(
			new Item(3L, "오늘네일", "02-123-4567", "서울특별시 관악구 남부순환로 1800", "2층 201호", ShopApprovalStatus.PENDING))));

		mockMvc.perform(get("/api/v1/admin/shops").param("approvalStatus", "PENDING"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.totalCount").value(1))
			.andExpect(jsonPath("$.result.shops[0].shopId").value(3))
			.andExpect(jsonPath("$.result.shops[0].shopName").value("오늘네일"))
			.andExpect(jsonPath("$.result.shops[0].shopPhone").value("02-123-4567"))
			.andExpect(jsonPath("$.result.shops[0].shopAddress").value("서울특별시 관악구 남부순환로 1800"))
			.andExpect(jsonPath("$.result.shops[0].detailAddress").value("2층 201호"))
			.andExpect(jsonPath("$.result.shops[0].approvalStatus").value("PENDING"));
	}

	// 승인 상태를 보내지 않으면 전체를 조회하는지 확인한다.
	@Test
	void getsAllApplicationsWithoutFilter() throws Exception {
		when(adminShopService.getList(null)).thenReturn(new ListResponse(0, List.of()));

		mockMvc.perform(get("/api/v1/admin/shops"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.totalCount").value(0));

		verify(adminShopService).getList(null);
	}

	// GET /api/v1/admin/shops/{shopId}가 입점 신청 상세를 응답하는지 확인한다.
	@Test
	void getsApplicationDetail() throws Exception {
		when(adminShopService.getDetail(3L)).thenReturn(new Detail(3L, "오늘네일", "02-123-4567", "010-0000-1001",
			"서울특별시 관악구 남부순환로 1800", "2층 201호", "국민은행", "12345678901234", "김사장",
			ShopApprovalStatus.PENDING, LocalDateTime.of(2026, 12, 18, 10, 0)));

		mockMvc.perform(get("/api/v1/admin/shops/3"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.shopOwnerPhone").value("010-0000-1001"))
			.andExpect(jsonPath("$.result.bankName").value("국민은행"))
			.andExpect(jsonPath("$.result.accountNumber").value("12345678901234"))
			.andExpect(jsonPath("$.result.accountHolder").value("김사장"))
			.andExpect(jsonPath("$.result.appliedAt").value("2026-12-18T10:00:00"));
	}

}
