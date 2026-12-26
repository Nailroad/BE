package nailroad.domain.auth.dto;

import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.util.StringUtils;

public record GoogleDTO(String providerUserId, String name, String email) {

	/** 이메일은 바뀔 수 있으므로, 구글이 계정마다 고정으로 주는 sub를 회원 식별값으로 쓴다. */
	public static GoogleDTO from(OAuth2User oauth2User) {
		String sub = oauth2User.getAttribute("sub");
		if (!StringUtils.hasText(sub)) {
			throw new AuthException(AuthErrorCode.GOOGLE_USER_ID_MISSING);
		}
		return new GoogleDTO(sub, oauth2User.getAttribute("name"), oauth2User.getAttribute("email"));
	}
}
