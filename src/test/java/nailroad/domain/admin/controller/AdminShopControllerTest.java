package nailroad.domain.admin.controller;

import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.Detail;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.ListResponse;
import nailroad.domain.admin.service.AdminShopService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.service.ShopDeletionService;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminShopControllerTest {

	private final AdminShopService adminShopService = mock(AdminShopService.class);
	private final ShopDeletionService shopDeletionService = mock(ShopDeletionService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
			new AdminShopController(adminShopService, shopDeletionService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	// GET /api/v1/admin/shops가 승인 상태 필터를 넘기고, 전체 건수와 입점 신청 카드 정보를 응답하는지 확인한다.
	@Test
	void getsApplicationList() throws Exception {
		when(adminShopService.getList(ShopApprovalStatus.PENDING)).thenReturn(new ListResponse(1, List.of(
			new Item(3L, "오늘네일", "02-123-4567", "서울특별시 관악구 남부순환로 1800", "2층 201호", ShopApprovalStatus.PENDING,
				12))));

		mockMvc.perform(get("/api/v1/admin/shops").param("approvalStatus", "PENDING"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.totalCount").value(1))
			.andExpect(jsonPath("$.result.shops[0].shopId").value(3))
			.andExpect(jsonPath("$.result.shops[0].shopName").value("오늘네일"))
			.andExpect(jsonPath("$.result.shops[0].shopPhone").value("02-123-4567"))
			.andExpect(jsonPath("$.result.shops[0].shopAddress").value("서울특별시 관악구 남부순환로 1800"))
			.andExpect(jsonPath("$.result.shops[0].detailAddress").value("2층 201호"))
			.andExpect(jsonPath("$.result.shops[0].approvalStatus").value("PENDING"))
			.andExpect(jsonPath("$.result.shops[0].designCount").value(12));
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
			ShopApprovalStatus.REJECTED, "사업자 정보를 확인할 수 없습니다.", LocalDateTime.of(2026, 12, 18, 10, 0)));

		mockMvc.perform(get("/api/v1/admin/shops/3"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.shopOwnerPhone").value("010-0000-1001"))
			.andExpect(jsonPath("$.result.bankName").value("국민은행"))
			.andExpect(jsonPath("$.result.accountNumber").value("12345678901234"))
			.andExpect(jsonPath("$.result.accountHolder").value("김사장"))
			.andExpect(jsonPath("$.result.rejectReason").value("사업자 정보를 확인할 수 없습니다."))
			.andExpect(jsonPath("$.result.appliedAt").value("2026-12-18T10:00:00"));
	}

	// PATCH /api/v1/admin/shops/{shopId}/approve가 입점 신청을 승인하는지 확인한다.
	@Test
	void approves() throws Exception {
		mockMvc.perform(patch("/api/v1/admin/shops/3/approve"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("입점 신청을 승인했습니다."));

		verify(adminShopService).approve(3L);
	}

	// PATCH /api/v1/admin/shops/{shopId}/reject가 반려 사유와 함께 입점 신청을 반려하는지 확인한다.
	@Test
	void rejectsWithReason() throws Exception {
		mockMvc.perform(patch("/api/v1/admin/shops/4/reject")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"사업자 정보를 확인할 수 없습니다.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("입점 신청을 반려했습니다."));

		verify(adminShopService).reject(4L, "사업자 정보를 확인할 수 없습니다.");
	}

	// 반려 사유는 선택이라 요청 본문 없이도 반려되는지 확인한다.
	@Test
	void rejectsWithoutBody() throws Exception {
		mockMvc.perform(patch("/api/v1/admin/shops/4/reject"))
			.andExpect(status().isOk());

		verify(adminShopService).reject(4L, null);
	}

	// 반려 사유가 100자를 넘으면 반려하지 않고 잘못된 요청으로 응답하는지 확인한다.
	@Test
	void refusesTooLongRejectReason() throws Exception {
		mockMvc.perform(patch("/api/v1/admin/shops/4/reject")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"" + "가".repeat(101) + "\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION400"));

		verify(adminShopService, never()).reject(anyLong(), any());
	}

	// DELETE /api/v1/admin/shops/{shopId}가 소유자 확인 없이 샵을 삭제하는지 확인한다.
	@Test
	void deletesShop() throws Exception {
		mockMvc.perform(delete("/api/v1/admin/shops/3"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("샵을 삭제했습니다."));

		verify(shopDeletionService).deleteByAdmin(3L);
	}

	// 승인 대기가 아닌 신청이면 서비스의 오류 코드를 그대로 응답하는지 확인한다.
	@Test
	void respondsConflictUnlessPending() throws Exception {
		doThrow(new CustomException(ShopErrorCode.NOT_PENDING)).when(adminShopService).approve(3L);

		mockMvc.perform(patch("/api/v1/admin/shops/3/approve"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SHOP_NOT_PENDING409"));
	}
}
