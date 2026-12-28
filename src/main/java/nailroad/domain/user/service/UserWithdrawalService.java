package nailroad.domain.user.service;

import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.auth.repository.RefreshTokenRepository;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.notification.repository.FcmTokenRepository;
import nailroad.domain.notification.repository.NotificationRepository;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationPaymentRepository;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopLikeRepository;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.code.UserErrorCode;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.LinkedSocialAccountRepository;
import nailroad.domain.user.repository.PhoneVerificationRepository;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserWithdrawalService {

	private final UserRepository userRepository;
	private final ShopRepository shopRepository;
	private final ReservationRepository reservationRepository;
	private final ReservationPaymentRepository reservationPaymentRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final FcmTokenRepository fcmTokenRepository;
	private final NotificationRepository notificationRepository;
	private final ShopLikeRepository shopLikeRepository;
	private final DesignLikeRepository designLikeRepository;
	private final PhoneVerificationRepository phoneVerificationRepository;
	private final LinkedSocialAccountRepository linkedSocialAccountRepository;

	/**
	 * 개인정보를 지우고 본인만 쓰는 데이터를 삭제한다.
	 * 지난 예약·견적·리뷰·약관 동의 기록은 샵 이력과 거래 기록이라 남긴다.
	 */
	@Transactional
	public void withdraw(Long userId) {
		LocalDateTime now = LocalDateTime.now();
		// 동시에 들어온 탈퇴 요청이 같은 회원을 두 번 처리하지 않도록 잠근다.
		User user = userRepository.findByIdForUpdate(userId)
			.filter(found -> found.getDeletedAt() == null)
			.orElseThrow(() -> new AuthException(AuthErrorCode.USER_NOT_FOUND));
		if (shopRepository.existsByUser_IdAndApprovalStatusNotAndDeletedAtIsNull(userId, ShopApprovalStatus.REJECTED)) {
			throw new CustomException(UserErrorCode.SHOP_EXISTS);
		}
		if (reservationRepository.existsByUser_IdAndStatusIn(userId, ReservationStatus.ACTIVE_STATUSES)) {
			throw new CustomException(UserErrorCode.ACTIVE_RESERVATION_EXISTS);
		}
		// 탈퇴하면 연락처가 지워져 환불할 수 없으므로, 환불이 끝날 때까지 막는다.
		if (reservationPaymentRepository.existsPendingRefundByUserId(userId)) {
			throw new CustomException(UserErrorCode.REFUND_PENDING);
		}

		refreshTokenRepository.deleteAllByUserId(userId);
		fcmTokenRepository.deleteAllByUserId(userId);
		notificationRepository.deleteAllByUserId(userId);
		shopLikeRepository.deleteAllByUserId(userId);
		designLikeRepository.deleteAllByUserId(userId);
		phoneVerificationRepository.deleteByUserId(userId);
		// 연결된 소셜 계정으로 다시 로그인하면 새 계정으로 가입되게 한다.
		linkedSocialAccountRepository.deleteAllByUserId(userId);
		// 여기까지 왔으면 거절되거나 삭제한 샵만 남아 있다. 샵에 적힌 사장님 개인 번호도 지운다.
		shopRepository.clearOwnerPhoneByUserId(userId);
		user.withdraw(now);
	}
}
