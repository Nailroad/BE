package nailroad.domain.auth.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

class GoogleDTOTest {

	@Test
	void mapsGoogleProfile() {
		GoogleDTO google = GoogleDTO.from(new DefaultOAuth2User(List.of(),
			Map.of("sub", "1098", "name", "서영", "email", "user@example.com"), "sub"));

		assertEquals(new GoogleDTO("1098", "서영", "user@example.com"), google);
	}

	@Test
	void allowsMissingNameAndEmail() {
		GoogleDTO google = GoogleDTO.from(new DefaultOAuth2User(List.of(), Map.of("sub", "1098"), "sub"));

		assertNull(google.name());
		assertNull(google.email());
	}

	@Test
	void rejectsMissingGoogleId() {
		var oauth2User = new DefaultOAuth2User(List.of(), Map.of("other", "value"), "other");

		AuthException exception = assertThrows(AuthException.class, () -> GoogleDTO.from(oauth2User));
		assertEquals(AuthErrorCode.GOOGLE_USER_ID_MISSING, exception.getErrorCode());
	}
}
