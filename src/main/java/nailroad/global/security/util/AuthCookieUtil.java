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
	 */
	public void applySiteAttributes(ResponseCookie.ResponseCookieBuilder cookie) {
		cookie.secure(secure).sameSite(sameSite);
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
