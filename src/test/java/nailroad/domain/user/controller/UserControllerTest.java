package nailroad.domain.user.controller;

import java.util.List;
import nailroad.domain.user.dto.MyLikeResponse.DesignItem;
import nailroad.domain.user.dto.MyLikeResponse.LikePage;
import nailroad.domain.user.dto.MyLikeResponse.ShopItem;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.service.MyLikeService;
import nailroad.domain.user.service.UserPreferenceService;
import nailroad.domain.user.service.UserWithdrawalService;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.handler.GlobalExceptionHandler;
import nailroad.global.response.ApiResponse;
import nailroad.global.security.util.AuthCookieUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserControllerTest {

	private final UserWithdrawalService withdrawalService = mock(UserWithdrawalService.class);
	private final MyLikeService myLikeService = mock(MyLikeService.class);
	private final UserPreferenceService preferenceService = mock(UserPreferenceService.class);
	private final UserController controller = new UserController(withdrawalService, myLikeService,
		preferenceService, new AuthCookieUtil(false, "Lax"));
	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
		.setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();
	private final User user = mock(User.class);

	private void authenticate() {
		when(user.getId()).thenReturn(7L);
		SecurityContextHolder.getContext()
			.setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
	}

	@AfterEach
	void clearAuthentication() {
		SecurityContextHolder.clearContext();
	}

	// 인증된 사용자 ID로 탈퇴를 요청하고, 리프레시 토큰 쿠키를 만료시키는지 확인한다.
	@Test
	void withdrawsAuthenticatedUserAndClearsRefreshCookie() {
		when(user.getId()).thenReturn(7L);
		MockHttpServletResponse response = new MockHttpServletResponse();

		ApiResponse<Void> result = controller.withdraw(user, response);

		assertEquals("COMMON200", result.getCode());
		verify(withdrawalService).withdraw(7L);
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
		verifyNoInteractions(withdrawalService);
	}

	// DELETE /api/v1/users/me 경로가 회원 탈퇴에 연결되는지 확인한다.
	@Test
	void mapsDeleteMeRoute() throws Exception {
		mockMvc.perform(delete("/api/v1/users/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("COMMON401"));
	}

	// GET /api/v1/users/me/likes/designs가 로그인한 사용자의 디자인 찜을 커서와 크기로 조회하는지 확인한다.
	@Test
	void getsDesignLikes() throws Exception {
		authenticate();
		when(myLikeService.getDesignLikes(7L, 30L, 2)).thenReturn(new LikePage<>(List.of(
			new DesignItem(7L, "https://images.example.com/designs/7.jpg", 300, 400),
			new DesignItem(6L, "https://images.example.com/designs/6.jpg", null, null)
		), 2, true, 21L, 30));

		mockMvc.perform(get("/api/v1/users/me/likes/designs").param("cursor", "30").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].designId").value(7))
			.andExpect(jsonPath("$.result.items[0].designImageUrl").value("https://images.example.com/designs/7.jpg"))
			.andExpect(jsonPath("$.result.items[0].image_width").value(300))
			.andExpect(jsonPath("$.result.items[0].image_height").value(400))
			.andExpect(jsonPath("$.result.items[1].image_width").value(nullValue()))
			.andExpect(jsonPath("$.result.items[1].image_height").value(nullValue()))
			.andExpect(jsonPath("$.result.hasNext").value(true))
			.andExpect(jsonPath("$.result.nextCursor").value(21))
			.andExpect(jsonPath("$.result.totalCount").value(30));
	}

	// GET /api/v1/users/me/likes/shops가 로그인한 사용자의 네일샵 찜을 조회하는지 확인한다.
	@Test
	void getsShopLikes() throws Exception {
		authenticate();
		when(myLikeService.getShopLikes(7L, null, null)).thenReturn(new LikePage<>(List.of(new ShopItem(3L, "손샘물",
			"https://images.example.com/shops/3/front.jpg", "서울특별시 서대문구 이대로 21")), 20, false, null, 1));

		mockMvc.perform(get("/api/v1/users/me/likes/shops"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].shopId").value(3))
			.andExpect(jsonPath("$.result.items[0].shopName").value("손샘물"))
			.andExpect(jsonPath("$.result.items[0].shopImageUrl").value("https://images.example.com/shops/3/front.jpg"))
			.andExpect(jsonPath("$.result.items[0].shopAddress").value("서울특별시 서대문구 이대로 21"))
			.andExpect(jsonPath("$.result.totalCount").value(1));
	}

	@ParameterizedTest
	@ValueSource(strings = {"designs", "shops"})
	void rejectsLikesWithoutAuthentication(String target) throws Exception {
		mockMvc.perform(get("/api/v1/users/me/likes/{target}", target))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("COMMON401"));
		verifyNoInteractions(myLikeService);
	}

	// PATCH /api/v1/users/me/preferred-tags가 로그인한 사용자의 취향 해시태그를 보낸 순서대로 저장하는지 확인한다.
	@Test
	void savesPreferredTags() throws Exception {
		authenticate();

		mockMvc.perform(patch("/api/v1/users/me/preferred-tags").contentType(MediaType.APPLICATION_JSON)
				.content("{\"tagNames\":[\"KNIT_NAIL\",\"SOFT_NAIL\"]}"))
			.andExpect(status().isOk());

		verify(preferenceService).changePreferredTags(7L, List.of("KNIT_NAIL", "SOFT_NAIL"));
	}

	// 해시태그 목록이 없거나 비어 있거나 빈 값이 있으면 저장하지 않고 잘못된 요청으로 응답하는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"tagNames\":[]}", "{\"tagNames\":[null]}", "{\"tagNames\":[\" \"]}"})
	void rejectsInvalidPreferredTags(String body) throws Exception {
		authenticate();

		mockMvc.perform(patch("/api/v1/users/me/preferred-tags").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest());

		verifyNoInteractions(preferenceService);
	}

	// 인증된 사용자가 없으면 취향을 저장하지 않고 인증 오류를 반환하는지 확인한다.
	@Test
	void rejectsPreferredTagsWithoutAuthentication() throws Exception {
		mockMvc.perform(patch("/api/v1/users/me/preferred-tags").contentType(MediaType.APPLICATION_JSON)
				.content("{\"tagNames\":[\"SOFT_NAIL\"]}"))
			.andExpect(status().isUnauthorized());

		verifyNoInteractions(preferenceService);
	}
}
