package nailroad.domain.user.controller;

import nailroad.domain.user.entity.User;
import nailroad.domain.user.service.UserWithdrawalService;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import nailroad.global.response.ApiResponse;
import nailroad.global.security.util.AuthCookieUtil;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserControllerTest {

	private final UserWithdrawalService service = mock(UserWithdrawalService.class);
	private final UserController controller = new UserController(service, new AuthCookieUtil(false, "Lax"));
	private final User user = mock(User.class);

	// 인증된 사용자 ID로 탈퇴를 요청하고, 리프레시 토큰 쿠키를 만료시키는지 확인한다.
	@Test
	void withdrawsAuthenticatedUserAndClearsRefreshCookie() {
		when(user.getId()).thenReturn(7L);
		MockHttpServletResponse response = new MockHttpServletResponse();

		ApiResponse<Void> result = controller.withdraw(user, response);

		assertEquals("COMMON200", result.getCode());
		verify(service).withdraw(7L);
		String cookie = response.getHeader(HttpHeaders.SET_COOKIE);
		assertNotNull(cookie);
		assertTrue(cookie.startsWith(AuthCookieUtil.REFRESH_COOKIE + "=;"));
		assertTrue(cookie.contains("Max-Age=0"));
	}

	// 인증된 사용자가 없으면 탈퇴를 요청하지 않고 인증 오류를 반환하는지 확인한다.
	@Test
	void rejectsWithdrawalWithoutAuthentication() {
		CustomException exception = assertThrows(CustomException.class,
			() -> controller.withdraw(null, new MockHttpServletResponse()));

		assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
		verifyNoInteractions(service);
	}

	// DELETE /api/v1/users/me 경로가 회원 탈퇴에 연결되는지 확인한다.
	@Test
	void mapsDeleteMeRoute() throws Exception {
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
			.setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
			.setControllerAdvice(new GlobalExceptionHandler())
			.build();

		mockMvc.perform(delete("/api/v1/users/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("COMMON401"));
	}
}
