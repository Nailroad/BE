package nailroad.global.security.handler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.auth.service.GoogleUserService;
import nailroad.domain.auth.service.KakaoUserService;
import nailroad.domain.auth.service.RefreshTokenService;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.service.SocialAccountLinkService;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.security.util.AuthCookieUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SocialLoginSuccessHandler implements AuthenticationSuccessHandler {

	private final KakaoUserService kakaoUserService;
	private final GoogleUserService googleUserService;
	private final RefreshTokenService refreshTokenService;
	private final SocialAccountLinkService socialAccountLinkService;
	private final LoginFailureRedirector failureRedirector;
	private final AuthCookieUtil authCookieUtil;

	@Value("${app.auth.success-redirect}")
	private String successRedirect;

	@Override
	public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
			Authentication authentication) throws IOException {
		try {
			User user = findOrCreate((OAuth2AuthenticationToken) authentication);
			linkPendingAccount(request, user);
			String refreshToken = refreshTokenService.issue(user);
			completeLogin(request, response, refreshToken);
		} catch (AuthException exception) {
			log.warn("소셜 로그인 후처리 거절: {}", exception.getErrorCode().getCode());
			failureRedirector.redirect(request, response, exception.getErrorCode());
		} catch (RuntimeException exception) {
			log.error("소셜 로그인 후처리 실패", exception);
			failureRedirector.redirect(request, response, GlobalErrorCode.INTERNAL_SERVER_ERROR);
		}
	}

	private User findOrCreate(OAuth2AuthenticationToken authentication) {
		String provider = authentication.getAuthorizedClientRegistrationId();
		return switch (provider) {
			case "kakao" -> kakaoUserService.findOrCreate(authentication.getPrincipal());
			case "google" -> googleUserService.findOrCreate(authentication.getPrincipal());
			default -> throw new IllegalStateException("Unsupported login provider: " + provider);
		};
	}

	/** 이 브라우저에서 가입하려던 다른 소셜 계정이 있으면 연결한다. 연결하지 못해도 로그인은 그대로 진행한다. */
	private void linkPendingAccount(HttpServletRequest request, User user) {
		HttpSession session = request.getSession(false);
		if (session == null || !(session.getAttribute(SocialAccountLinkService.PENDING_USER_ID) instanceof Long pendingUserId)) {
			return;
		}
		try {
			socialAccountLinkService.link(pendingUserId, user.getId());
		} catch (CustomException exception) {
			log.warn("소셜 계정 연결 거절: {}", exception.getErrorCode().getCode());
		} catch (RuntimeException exception) {
			log.error("소셜 계정 연결 실패", exception);
		}
	}

	private void completeLogin(HttpServletRequest request, HttpServletResponse response, String refreshToken)
			throws IOException {
		invalidateSession(request);
		response.addHeader(HttpHeaders.SET_COOKIE, authCookieUtil.refreshToken(refreshToken).toString());
		response.sendRedirect(successRedirect);
	}

	private void invalidateSession(HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
	}
}
