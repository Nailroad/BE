package nailroad.domain.admin.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import nailroad.domain.admin.dto.response.AdminTokenResponse;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.auth.service.JwtService;
import nailroad.global.code.BaseErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AdminAuthServiceTest {

	private static final String LOGIN_ID = "nailroad-admin";
	private static final String PASSWORD = "correct horse battery staple";
	private static final String PASSWORD_HASH = new BCryptPasswordEncoder(4).encode(PASSWORD);

	private final JwtService jwtService = new JwtService("0123456789abcdef0123456789abcdef");
	private final AdminAuthService service = new AdminAuthService(LOGIN_ID, PASSWORD_HASH, jwtService);

	// 아이디와 비밀번호가 맞으면 관리자 토큰을 발급하는지 확인한다.
	@Test
	void issuesAdminTokenForCorrectCredentials() {
		AdminTokenResponse response = service.login(LOGIN_ID, PASSWORD);

		assertTrue(jwtService.isAdmin(jwtService.decode(response.accessToken())));
		assertEquals("Bearer", response.tokenType());
		assertEquals(JwtService.ADMIN_TOKEN_TTL.toSeconds(), response.expiresInSeconds());
	}

	// 아이디나 비밀번호가 틀리면 같은 오류로 거절하는지 확인한다.
	@ParameterizedTest
	@CsvSource({"wrong-admin, correct horse battery staple", "nailroad-admin, wrong password"})
	void rejectsWrongCredentials(String loginId, String password) {
		assertFailure(AuthErrorCode.ADMIN_LOGIN_FAILED, () -> service.login(loginId, password));
	}

	// 관리자 계정이 설정되지 않았으면 빈 값으로도 로그인할 수 없는지 확인한다.
	// 비밀번호만 설정되고 아이디가 빠진 경우에도, 빈 아이디와 맞는 비밀번호로 로그인되면 안 된다.
	@Test
	void rejectsWhenAccountIsNotConfigured() {
		AdminAuthService unconfigured = new AdminAuthService("", "", jwtService);
		AdminAuthService withoutLoginId = new AdminAuthService("", PASSWORD_HASH, jwtService);

		assertFailure(AuthErrorCode.ADMIN_LOGIN_FAILED, () -> unconfigured.login("", ""));
		assertFailure(AuthErrorCode.ADMIN_LOGIN_FAILED, () -> withoutLoginId.login("", PASSWORD));
	}

	private void assertFailure(BaseErrorCode errorCode, Executable login) {
		AuthException exception = assertThrows(AuthException.class, login);
		assertEquals(errorCode, exception.getErrorCode());
	}
}
