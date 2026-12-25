package nailroad.domain.auth.service;

import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.dto.GoogleDTO;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.LinkedSocialAccountRepository;
import nailroad.domain.user.repository.UserRepository;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GoogleUserService {

	private final UserRepository userRepository;
	private final LinkedSocialAccountRepository linkedSocialAccountRepository;

	@Transactional
	public User findOrCreate(OAuth2User googleUser) {
		GoogleDTO google = GoogleDTO.from(googleUser);
		return userRepository.findByAuthProviderAndProviderUserId(AuthProvider.GOOGLE, google.providerUserId())
			.or(() -> linkedSocialAccountRepository.findUser(AuthProvider.GOOGLE, google.providerUserId()))
			.orElseGet(() -> userRepository.save(User.builder()
				.authProvider(AuthProvider.GOOGLE)
				.providerUserId(google.providerUserId())
				.name(google.name())
				.email(google.email())
				.build()));
	}
}
