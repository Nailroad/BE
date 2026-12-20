package nailroad.domain.admin.service;

import nailroad.domain.admin.dto.response.AdminTokenResponse;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.auth.service.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

/** 운영 관리자 계정 하나로 로그인한다. 계정은 회원과 분리되어 환경 변수로만 관리한다. */
@Service
public class AdminAuthService {

	private final String loginId;
	private final String passwordHash;
	private final JwtService jwtService;
	private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

	public AdminAuthService(
		@Value("${app.admin.login-id:}") String loginId,
		@Value("${app.admin.password-hash:}") String passwordHash,
		JwtService jwtService
	) {
		this.loginId = loginId;
		this.passwordHash = passwordHash;
		this.jwtService = jwtService;
	}

	public AdminTokenResponse login(String requestedLoginId, String password) {
		if (!matches(requestedLoginId, password)) {
			throw new AuthException(AuthErrorCode.ADMIN_LOGIN_FAILED);
		}
		return new AdminTokenResponse(jwtService.issueAdmin(), "Bearer", JwtService.ADMIN_TOKEN_TTL.toSeconds());
	}

	/** 계정이 설정되지 않았으면 어떤 값으로도 로그인할 수 없다. */
	private boolean matches(String requestedLoginId, String password) {
		if (loginId.isBlank() || passwordHash.isBlank()) {
			return false;
		}
		return loginId.equals(requestedLoginId) && passwordEncoder.matches(password, passwordHash);
	}
}
