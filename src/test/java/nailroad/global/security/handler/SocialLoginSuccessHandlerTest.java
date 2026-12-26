package nailroad.global.security.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.auth.service.GoogleUserService;
import nailroad.domain.auth.service.KakaoUserService;
import nailroad.domain.auth.service.RefreshTokenService;
import nailroad.domain.user.code.PhoneErrorCode;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.exception.PhoneException;
import nailroad.domain.user.service.SocialAccountLinkService;
import nailroad.global.security.util.AuthCookieUtil;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.util.ReflectionTestUtils;

class SocialLoginSuccessHandlerTest {

	private static final String FAILURE_URL = "http://localhost:5173/login";

	private final KakaoUserService kakaoUserService = mock(KakaoUserService.class);
	private final GoogleUserService googleUserService = mock(GoogleUserService.class);
	private final RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
	private final SocialAccountLinkService socialAccountLinkService = mock(SocialAccountLinkService.class);
	private final LoginFailureRedirector redirector = new LoginFailureRedirector(FAILURE_URL);
	private final SocialLoginSuccessHandler handler = new SocialLoginSuccessHandler(kakaoUserService,
		googleUserService, refreshTokenService, socialAccountLinkService, redirector, new AuthCookieUtil(false, "Lax"));
	private final DefaultOAuth2User kakaoUser = new DefaultOAuth2User(List.of(), Map.of("id", 123L), "id");

	@Test
	void callbackSetsOnlyRefreshCookie() throws Exception {
		ReflectionTestUtils.setField(handler, "successRedirect", "/auth/login-complete");
		User user = User.builder().authProvider(AuthProvider.KAKAO).providerUserId("123").build();
		when(kakaoUserService.findOrCreate(kakaoUser)).thenReturn(user);
		when(refreshTokenService.issue(user)).thenReturn("refresh-value");
		MockHttpServletResponse response = new MockHttpServletResponse();

		handler.onAuthenticationSuccess(new MockHttpServletRequest(), response, authentication());

		assertEquals("/auth/login-complete", response.getRedirectedUrl());
		assertTrue(response.getHeader("Set-Cookie").contains("REFRESH_TOKEN=refresh-value"));
		assertTrue(response.getHeader("Set-Cookie").contains("HttpOnly"));
		assertFalse(response.getHeader("Set-Cookie").contains("NR_ACCESS"));
	}

	// 이 브라우저에서 가입하려던 소셜 계정이 있으면 로그인한 회원에 연결하고, 연결에 실패해도 로그인은 되는지 확인한다.
	@Test
	void linksPendingAccountAndLogsInEvenIfLinkFails() throws Exception {
		ReflectionTestUtils.setField(handler, "successRedirect", "/auth/login-complete");
		User user = User.builder().authProvider(AuthProvider.KAKAO).providerUserId("123").build();
		ReflectionTestUtils.setField(user, "id", 1L);
		when(kakaoUserService.findOrCreate(kakaoUser)).thenReturn(user);
		when(refreshTokenService.issue(user)).thenReturn("refresh-value");
		when(socialAccountLinkService.link(2L, 1L)).thenThrow(new PhoneException(PhoneErrorCode.NOT_VERIFIED));
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.getSession().setAttribute(SocialAccountLinkService.PENDING_USER_ID, 2L);
		MockHttpServletResponse response = new MockHttpServletResponse();

		handler.onAuthenticationSuccess(request, response, authentication());

		verify(socialAccountLinkService).link(2L, 1L);
		assertEquals("/auth/login-complete", response.getRedirectedUrl());
		assertTrue(response.getHeader("Set-Cookie").contains("REFRESH_TOKEN=refresh-value"));
	}

	@Test
	void postProcessingErrorRedirectsToFrontendWithCode() throws Exception {
		when(kakaoUserService.findOrCreate(kakaoUser))
			.thenThrow(new AuthException(AuthErrorCode.KAKAO_USER_ID_MISSING));
		MockHttpServletResponse response = new MockHttpServletResponse();

		handler.onAuthenticationSuccess(new MockHttpServletRequest(), response, authentication());

		assertEquals(FAILURE_URL + "?error=AUTH_KAKAO_USER502", response.getRedirectedUrl());
		assertNull(response.getHeader("Set-Cookie"));
		assertEquals("", response.getContentAsString());
	}

	@Test
	void oauthFailureRedirectsToFrontendWithCode() throws Exception {
		MockHttpServletResponse response = new MockHttpServletResponse();

		new SocialLoginFailureHandler(redirector).onAuthenticationFailure(new MockHttpServletRequest(), response,
			new BadCredentialsException("denied"));

		assertEquals(FAILURE_URL + "?error=AUTH_KAKAO_LOGIN401", response.getRedirectedUrl());
	}

	@Test
	void googleLoginUsesGoogleAccount() throws Exception {
		ReflectionTestUtils.setField(handler, "successRedirect", "/auth/login-complete");
		DefaultOAuth2User googleUser = new DefaultOAuth2User(List.of(), Map.of("sub", "g-1"), "sub");
		User user = User.builder().authProvider(AuthProvider.GOOGLE).providerUserId("g-1").build();
		when(googleUserService.findOrCreate(googleUser)).thenReturn(user);
		when(refreshTokenService.issue(user)).thenReturn("google-refresh");
		MockHttpServletResponse response = new MockHttpServletResponse();

		handler.onAuthenticationSuccess(new MockHttpServletRequest(), response,
			new OAuth2AuthenticationToken(googleUser, List.of(), "google"));

		assertEquals("/auth/login-complete", response.getRedirectedUrl());
		assertTrue(response.getHeader("Set-Cookie").contains("REFRESH_TOKEN=google-refresh"));
		verifyNoInteractions(kakaoUserService);
	}

	@Test
	void googleFailureRedirectsWithGoogleCode() throws Exception {
		MockHttpServletResponse response = new MockHttpServletResponse();

		new SocialLoginFailureHandler(redirector).onAuthenticationFailure(
			new MockHttpServletRequest("GET", "/auth/google/callback"), response, new BadCredentialsException("denied"));

		assertEquals(FAILURE_URL + "?error=AUTH_GOOGLE_LOGIN401", response.getRedirectedUrl());
	}

	private OAuth2AuthenticationToken authentication() {
		return new OAuth2AuthenticationToken(kakaoUser, List.of(), "kakao");
	}
}
