package nailroad.domain.admin.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import nailroad.domain.admin.dto.response.AdminTokenResponse;
import nailroad.domain.admin.service.AdminAuthService;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AdminAuthControllerTest {

	private final AdminAuthService adminAuthService = mock(AdminAuthService.class);
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AdminAuthController(adminAuthService))
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	// POST /api/v1/admin/auth/login이 아이디와 비밀번호로 관리자 토큰을 받는지 확인한다.
	@Test
	void logsIn() throws Exception {
		when(adminAuthService.login("nailroad-admin", "password"))
			.thenReturn(new AdminTokenResponse("token", "Bearer", 7200));

		mockMvc.perform(post("/api/v1/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"loginId\": \"nailroad-admin\", \"password\": \"password\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.accessToken").value("token"))
			.andExpect(jsonPath("$.result.tokenType").value("Bearer"))
			.andExpect(jsonPath("$.result.expiresInSeconds").value(7200));
	}

	// 아이디나 비밀번호가 비어 있으면 로그인을 시도하지 않고 잘못된 요청으로 응답하는지 확인한다.
	@Test
	void rejectsBlankCredentials() throws Exception {
		mockMvc.perform(post("/api/v1/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"loginId\": \" \", \"password\": \"\"}"))
			.andExpect(status().isBadRequest());

		verify(adminAuthService, never()).login(anyString(), anyString());
	}
}
