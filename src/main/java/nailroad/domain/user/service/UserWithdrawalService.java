package nailroad.domain.user.service;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.auth.repository.RefreshTokenRepository;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.notification.repository.FcmTokenRepository;
import nailroad.domain.notification.repository.NotificationRepository;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopLikeRepository;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.code.UserErrorCode;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.PhoneVerificationRepository;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserWithdrawalService {

	/** 방문 시각과 상관없이 아직 끝나지 않은 예약 상태 */
	private static final Set<ReservationStatus> IN_PROGRESS = EnumSet.of(ReservationStatus.REQUESTED,
		ReservationStatus.DEPOSIT_PENDING, ReservationStatus.DEPOSIT_CONFIRMED, ReservationStatus.CHANGE_REQUESTED);
	/** 방문이 끝나야(시술 종료 시각이 지나야) 끝난 것으로 보는 예약 상태 */
	private static final Set<ReservationStatus> SCHEDULED = EnumSet.of(ReservationStatus.CONFIRMED,
		ReservationStatus.CHANGED);

	private final UserRepository userRepository;
	private final ShopRepository shopRepository;
	private final ReservationRepository reservationRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final FcmTokenRepository fcmTokenRepository;
	private final NotificationRepository notificationRepository;
	private final ShopLikeRepository shopLikeRepository;
	private final DesignLikeRepository designLikeRepository;
	private final PhoneVerificationRepository phoneVerificationRepository;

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
		if (shopRepository.existsByUser_IdAndApprovalStatusNot(userId, ShopApprovalStatus.REJECTED)) {
			throw new CustomException(UserErrorCode.SHOP_EXISTS);
		}
		if (reservationRepository.existsActiveByUserId(userId, IN_PROGRESS, SCHEDULED, now)) {
			throw new CustomException(UserErrorCode.ACTIVE_RESERVATION_EXISTS);
		}

		refreshTokenRepository.deleteAllByUserId(userId);
		fcmTokenRepository.deleteAllByUserId(userId);
		notificationRepository.deleteAllByUserId(userId);
		shopLikeRepository.deleteAllByUserId(userId);
		designLikeRepository.deleteAllByUserId(userId);
		phoneVerificationRepository.deleteByUserId(userId);
		// 여기까지 왔으면 거절된 샵만 남아 있다. 샵에 적힌 사장님 개인 번호도 지운다.
		shopRepository.clearOwnerPhoneByUserId(userId);
		user.withdraw(now);
	}
}
