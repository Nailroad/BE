package nailroad.domain.user.service;

import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.auth.repository.RefreshTokenRepository;
import nailroad.domain.user.entity.LinkedSocialAccount;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.LinkedSocialAccountRepository;
import nailroad.domain.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SocialAccountLinkService {

	/** 이미 가입한 번호를 인증한 임시 회원의 ID를 담는 세션 키. */
	public static final String PENDING_USER_ID = "PENDING_LINK_USER_ID";

	private final UserRepository userRepository;
	private final LinkedSocialAccountRepository linkedSocialAccountRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final PhoneVerificationService phoneVerificationService;

	/**
	 * 가입 중이던 소셜 계정을 방금 로그인한 기존 회원에 연결하고 임시 회원을 지운다.
	 * 번호 주인이 바뀌었을 수 있어 번호 인증만으로는 연결하지 않고, 같은 브라우저에서 기존 회원으로 로그인했을 때만 부른다.
	 * 임시 회원이 10분 안에 인증한 번호가 기존 회원의 번호와 다르면 예외가 난다. 같은 소셜이 이미 있으면 연결하지 않는다.
	 */
	@Transactional
	public boolean link(Long signingUpId, Long memberId) {
		// 가입 완료와 같은 순서(가입 중인 회원 → 인증 기록)로 잠가 교착을 막는다.
		User signingUp = findForUpdate(signingUpId);
		if (signingUpId.equals(memberId) || signingUp.getOnboardingCompletedAt() != null) {
			return false;
		}
		User member = findForUpdate(memberId);
		if (!member.isOnboardingComplete() || hasProvider(member, signingUp.getAuthProvider())) {
			return false;
		}
		phoneVerificationService.consumeVerified(signingUpId, member.getPhone());
		linkedSocialAccountRepository.save(
			new LinkedSocialAccount(member, signingUp.getAuthProvider(), signingUp.getProviderUserId()));
		refreshTokenRepository.deleteAllByUserId(signingUpId);
		userRepository.delete(signingUp);
		return true;
	}

	private User findForUpdate(Long userId) {
		return userRepository.findByIdForUpdate(userId)
			.filter(found -> found.getDeletedAt() == null)
			.orElseThrow(() -> new AuthException(AuthErrorCode.USER_NOT_FOUND));
	}

	private boolean hasProvider(User member, AuthProvider provider) {
		return member.getAuthProvider() == provider
			|| linkedSocialAccountRepository.existsByUser_IdAndAuthProvider(member.getId(), provider);
	}
}
