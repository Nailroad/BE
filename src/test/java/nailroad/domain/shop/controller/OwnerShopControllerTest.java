package nailroad.domain.shop.controller;

import java.util.List;
import nailroad.domain.shop.dto.response.OwnerShopResponse;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.service.OwnerShopService;
import nailroad.domain.user.entity.User;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OwnerShopControllerTest {

	private final OwnerShopService ownerShopService = mock(OwnerShopService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new OwnerShopController(ownerShopService))
		.setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();
	private final User owner = mock(User.class);

	@BeforeEach
	void authenticate() {
		when(owner.getId()).thenReturn(5L);
		SecurityContextHolder.getContext()
			.setAuthentication(new UsernamePasswordAuthenticationToken(owner, null, List.of()));
	}

	@AfterEach
	void clearAuthentication() {
		SecurityContextHolder.clearContext();
	}

	// GET /api/v1/owner/shop이 로그인한 사장님의 샵과 등록 단계별 완료 여부를 응답하는지 확인한다.
	@Test
	void getsMyShop() throws Exception {
		when(ownerShopService.getMyShop(5L)).thenReturn(new OwnerShopResponse(3L, "오늘네일", ShopApprovalStatus.REJECTED,
			"사업자 정보를 확인할 수 없습니다.", "02-123-4567", "010-0000-1001", "서울특별시 관악구 남부순환로 1800", "2층 201호",
			"국민은행", "12345678901234", "김사장", 2, List.of(),
			List.of(new OwnerShopResponse.Image("shops/3/a.jpg", "https://images.example.com/shops/3/a.jpg"))));

		mockMvc.perform(get("/api/v1/owner/shop"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.shopId").value(3))
			.andExpect(jsonPath("$.result.approvalStatus").value("REJECTED"))
			.andExpect(jsonPath("$.result.rejectReason").value("사업자 정보를 확인할 수 없습니다."))
			.andExpect(jsonPath("$.result.shopOwnerPhone").value("010-0000-1001"))
			.andExpect(jsonPath("$.result.accountHolder").value("김사장"))
			.andExpect(jsonPath("$.result.completedSteps").value(2))
			.andExpect(jsonPath("$.result.images[0].imageKey").value("shops/3/a.jpg"))
			.andExpect(jsonPath("$.result.images[0].imageUrl").value("https://images.example.com/shops/3/a.jpg"));
	}

	// 등록한 샵이 없으면 result를 null로 응답하는지 확인한다.
	@Test
	void respondsNullWithoutShop() throws Exception {
		mockMvc.perform(get("/api/v1/owner/shop"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result").doesNotExist());
	}
}
