package nailroad.global.security.handler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nailroad.domain.auth.code.AuthErrorCode;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SocialLoginFailureHandler implements AuthenticationFailureHandler {

	private static final String GOOGLE_CALLBACK = "/auth/google/callback";

	private final LoginFailureRedirector failureRedirector;

	/** 실패하면 인증 정보가 없어서, 어느 소셜 로그인인지는 콜백 경로로 구분한다. */
	@Override
	public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
			AuthenticationException exception) throws IOException {
		AuthErrorCode errorCode = request.getRequestURI().endsWith(GOOGLE_CALLBACK)
			? AuthErrorCode.GOOGLE_LOGIN_FAILED
			: AuthErrorCode.KAKAO_LOGIN_FAILED;
		log.warn("소셜 로그인 실패({}): {}", errorCode.getCode(), exception.getMessage());
		failureRedirector.redirect(request, response, errorCode);
	}
}
