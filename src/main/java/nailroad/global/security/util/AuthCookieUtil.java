package nailroad.global.security.util;

import java.time.Duration;
import nailroad.domain.auth.service.RefreshTokenService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class AuthCookieUtil {

	public static final String REFRESH_COOKIE = "REFRESH_TOKEN";

	private final boolean secure;
	private final String sameSite;

	public AuthCookieUtil(@Value("${app.auth.cookie-secure}") boolean secure,
			@Value("${app.auth.cookie-same-site}") String sameSite) {
		// 브라우저는 Secure 없는 SameSite=None 쿠키를 저장하지 않아 /reissue가 조용히 403이 되므로 시작할 때 막는다.
		if ("None".equalsIgnoreCase(sameSite) && !secure) {
			throw new IllegalStateException("AUTH_COOKIE_SAME_SITE=None은 AUTH_COOKIE_SECURE=true와 함께 써야 합니다.");
		}
		this.secure = secure;
		this.sameSite = sameSite;
	}

	public ResponseCookie refreshToken(String token) {
		return cookie(token, RefreshTokenService.REFRESH_TOKEN_TTL);
	}

	public ResponseCookie clearRefreshToken() {
		return cookie("", Duration.ZERO);
	}

	/**
	 * 인증 쿠키가 공통으로 쓰는 Secure·SameSite 속성을 입힌다.
	 * CSRF 쿠키(XSRF-TOKEN)도 리프레시 토큰 쿠키와 같은 속성이어야 다른 사이트의 프론트에서 /reissue를 부를 때 함께 실린다.
	 * Secure는 켜는 방향으로만 적용한다. CSRF 저장소가 HTTPS 요청에 먼저 붙인 Secure를 설정값 false로 지우지 않기 위해서다.
	 */
	public void applySiteAttributes(ResponseCookie.ResponseCookieBuilder cookie) {
		if (secure) {
			cookie.secure(true);
		}
		cookie.sameSite(sameSite);
	}

	private ResponseCookie cookie(String value, Duration maxAge) {
		ResponseCookie.ResponseCookieBuilder cookie = ResponseCookie.from(REFRESH_COOKIE, value)
			.httpOnly(true)
			.path("/api/v1/auth")
			.maxAge(maxAge);
		applySiteAttributes(cookie);
		return cookie.build();
	}
}
