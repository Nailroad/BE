package nailroad.global.security.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

class AuthCookieUtilTest {

	@Test
	void refusesSameSiteNoneWithoutSecure() {
		assertThrows(IllegalStateException.class, () -> new AuthCookieUtil(false, "None"));
		assertThrows(IllegalStateException.class, () -> new AuthCookieUtil(false, "none"));
	}

	@Test
	void acceptsSameSiteNoneWithSecure() {
		ResponseCookie cookie = new AuthCookieUtil(true, "None").refreshToken("token");

		assertTrue(cookie.isSecure());
		assertEquals("None", cookie.getSameSite());
	}

	@Test
	void keepsSecureAlreadySetByHttpsRequestWhenSecureSettingIsOff() {
		// CSRF 저장소는 HTTPS 요청이면 Secure를 먼저 붙인 뒤 커스터마이저를 부른다.
		ResponseCookie.ResponseCookieBuilder cookie = ResponseCookie.from("XSRF-TOKEN", "value").secure(true);

		new AuthCookieUtil(false, "Lax").applySiteAttributes(cookie);

		ResponseCookie built = cookie.build();
		assertTrue(built.isSecure());
		assertEquals("Lax", built.getSameSite());
	}

	@Test
	void refreshCookieIsNotSecureWhenSecureSettingIsOff() {
		ResponseCookie cookie = new AuthCookieUtil(false, "Lax").refreshToken("token");

		assertFalse(cookie.isSecure());
		assertEquals("Lax", cookie.getSameSite());
	}
}
