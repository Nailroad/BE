package nailroad.domain.design.controller;

import nailroad.domain.design.service.DesignLikeService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import nailroad.global.response.ApiResponse;
import org.junit.jupiter.api.Test;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DesignLikeControllerTest {

	private final DesignLikeService service = mock(DesignLikeService.class);
	private final DesignLikeController controller = new DesignLikeController(service);
	private final User user = mock(User.class);

	// 인증된 사용자 ID와 디자인 ID로 좋아요를 요청하는지 확인한다.
	@Test
	void likesDesignForAuthenticatedUser() {
		when(user.getId()).thenReturn(7L);

		ApiResponse<Void> response = controller.like(user, 17L);

		assertEquals("COMMON200", response.getCode());
		verify(service).like(7L, 17L);
	}

	// 인증된 사용자가 없으면 좋아요를 요청하지 않고 인증 오류를 반환하는지 확인한다.
	@Test
	void rejectsLikeWithoutAuthentication() {
		CustomException exception = assertThrows(CustomException.class, () -> controller.like(null, 17L));

		assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
		verifyNoInteractions(service);
	}

	// PUT /api/v1/designs/{designId}/like 경로가 좋아요에 연결되는지 확인한다.
	@Test
	void mapsPutLikeRoute() throws Exception {
		mockMvc().perform(put("/api/v1/designs/17/like"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("COMMON401"));
	}

	// 인증된 사용자 ID와 디자인 ID로 좋아요 취소를 요청하는지 확인한다.
	@Test
	void unlikesDesignForAuthenticatedUser() {
		when(user.getId()).thenReturn(7L);

		ApiResponse<Void> response = controller.unlike(user, 17L);

		assertEquals("COMMON200", response.getCode());
		verify(service).unlike(7L, 17L);
	}

	// 인증된 사용자가 없으면 좋아요 취소를 요청하지 않고 인증 오류를 반환하는지 확인한다.
	@Test
	void rejectsUnlikeWithoutAuthentication() {
		CustomException exception = assertThrows(CustomException.class, () -> controller.unlike(null, 17L));

		assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
		verifyNoInteractions(service);
	}

	// DELETE /api/v1/designs/{designId}/like 경로가 좋아요 취소에 연결되는지 확인한다.
	@Test
	void mapsDeleteLikeRoute() throws Exception {
		mockMvc().perform(delete("/api/v1/designs/17/like"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("COMMON401"));
	}

	private MockMvc mockMvc() {
		return MockMvcBuilders.standaloneSetup(controller)
			.setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
			.setControllerAdvice(new GlobalExceptionHandler())
			.build();
	}
}
