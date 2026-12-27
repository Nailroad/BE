package nailroad.domain.design.controller;

import java.util.List;
import nailroad.domain.design.dto.request.DesignOrderRequest;
import nailroad.domain.design.dto.response.ShopDesignResponse;
import nailroad.domain.design.service.DesignRegistrationService;
import nailroad.domain.design.service.DesignService;
import nailroad.domain.design.service.ShopDesignService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopDesignControllerTest {

	private final ShopDesignService service = mock(ShopDesignService.class);
	private final DesignService designService = mock(DesignService.class);
	private final ShopDesignController controller =
		new ShopDesignController(mock(DesignRegistrationService.class), service, designService);
	private final User user = mock(User.class);

	// 인증된 사용자 ID로 목록 조회·삭제·순서 변경을 요청하는지 확인한다.
	@Test
	void passesAuthenticatedUserToService() {
		when(user.getId()).thenReturn(7L);
		List<ShopDesignResponse> designs = List.of(new ShopDesignResponse(3L, "봄 네일", "https://image", 300, 400));
		when(service.getDesigns(7L, 17L)).thenReturn(designs);

		assertEquals(designs, controller.getDesigns(user, 17L).getResult());
		controller.delete(user, 17L, 3L);
		controller.changeOrder(user, 17L, new DesignOrderRequest(List.of(3L, 1L)));

		verify(service).delete(7L, 17L, 3L);
		verify(service).changeOrder(7L, 17L, List.of(3L, 1L));
	}

	// 고객용 목록은 로그인하지 않아도 조회하고, 로그인했으면 그 회원의 좋아요 여부를 반영하는지 확인한다.
	@Test
	void getsShopDesignsWithOrWithoutLogin() throws Exception {
		when(user.getId()).thenReturn(7L);

		mockMvc().perform(get("/api/v1/shops/17/designs")).andExpect(status().isOk());
		controller.getShopDesigns(user, 17L);

		verify(designService).getShopDesigns(null, 17L);
		verify(designService).getShopDesigns(7L, 17L);
	}

	// 인증된 사용자가 없으면 서비스를 부르지 않고 인증 오류를 반환하는지 확인한다.
	@Test
	void rejectsWithoutAuthentication() {
		List.<Runnable>of(
			() -> controller.getDesigns(null, 17L),
			() -> controller.delete(null, 17L, 3L),
			() -> controller.changeOrder(null, 17L, new DesignOrderRequest(List.of(3L)))
		).forEach(call -> assertEquals(GlobalErrorCode.UNAUTHORIZED,
			assertThrows(CustomException.class, call::run).getErrorCode()));
		verifyNoInteractions(service);
	}

	// 세 API의 경로가 연결되는지 확인한다. 로그인하지 않았으므로 컨트롤러까지 가면 401이다.
	@Test
	void mapsRoutes() throws Exception {
		mockMvc().perform(get("/api/v1/shops/17/designs/manage")).andExpect(status().isUnauthorized());
		mockMvc().perform(delete("/api/v1/shops/17/designs/3")).andExpect(status().isUnauthorized());
		mockMvc().perform(put("/api/v1/shops/17/designs/order").contentType(MediaType.APPLICATION_JSON)
			.content("{\"designIds\":[3,1]}")).andExpect(status().isUnauthorized());
	}

	// 디자인 ID가 없거나 비어 있거나 null이 섞이면 400을 반환하는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"designIds\":[]}", "{\"designIds\":[3,null]}"})
	void rejectsInvalidOrderBody(String body) throws Exception {
		mockMvc().perform(put("/api/v1/shops/17/designs/order").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest());
	}

	private MockMvc mockMvc() {
		return MockMvcBuilders.standaloneSetup(controller)
			.setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
			.setControllerAdvice(new GlobalExceptionHandler())
			.build();
	}
}
