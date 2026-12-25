package nailroad.domain.user.service;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.repository.RefreshTokenRepository;
import nailroad.domain.user.entity.LinkedSocialAccount;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.LinkedSocialAccountRepository;
import nailroad.domain.user.repository.PhoneVerificationRepository;
import nailroad.domain.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SocialAccountLinkService {

	private final UserRepository userRepository;
	private final LinkedSocialAccountRepository linkedSocialAccountRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final PhoneVerificationRepository phoneVerificationRepository;

	/**
	 * 방금 인증한 번호로 이미 가입한 회원이 있으면, 가입 중이던 소셜 계정을 그 회원에 연결하고 임시 회원을 지운다.
	 * 로그인 쿠키(리프레시 토큰)도 기존 회원으로 옮겨서, 프론트는 재발급만 하면 기존 회원으로 로그인된다.
	 * 같은 소셜의 다른 계정이면 번호 주인이 바뀌었을 수 있어 연결하지 않는다. 이 경우 가입 완료 단계에서 409로 막힌다.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean linkToPhoneOwner(User signingUp, String phone) {
		if (signingUp.getOnboardingCompletedAt() != null) {
			return false;
		}
		Optional<User> found = userRepository.findByPhoneForUpdate(phone)
			.filter(owner -> !owner.getId().equals(signingUp.getId()));
		if (found.isEmpty() || hasProvider(found.get(), signingUp.getAuthProvider())) {
			return false;
		}
		User owner = found.get();
		linkedSocialAccountRepository.save(
			new LinkedSocialAccount(owner, signingUp.getAuthProvider(), signingUp.getProviderUserId()));
		refreshTokenRepository.moveAll(signingUp.getId(), owner);
		phoneVerificationRepository.deleteByUserId(signingUp.getId());
		userRepository.deleteRowById(signingUp.getId());
		return true;
	}

	private boolean hasProvider(User owner, AuthProvider provider) {
		return owner.getAuthProvider() == provider
			|| linkedSocialAccountRepository.existsByUser_IdAndAuthProvider(owner.getId(), provider);
	}
}
