package nailroad.domain.design.service;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignLike;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class DesignLikeService {

	private final EntityManager entityManager;
	private final DesignRepository designRepository;
	private final DesignLikeRepository designLikeRepository;
	private final UserRepository userRepository;
	private final TransactionTemplate transactionTemplate;

	/** 승인된 샵의 디자인에 좋아요한다. 이미 좋아요한 디자인이면 그대로 성공한다. */
	public void like(Long userId, Long designId) {
		designRepository.findByIdAndVisibleTrueAndDeletedAtIsNull(designId)
			.filter(design -> design.getShop().getApprovalStatus() == ShopApprovalStatus.APPROVED)
			.orElseThrow(() -> new CustomException(DesignErrorCode.DESIGN_NOT_FOUND));
		if (designLikeRepository.existsByUser_IdAndDesign_Id(userId, designId)) {
			return;
		}
		try {
			// 동시 요청이 먼저 저장하면 unique 제약 위반으로 이 트랜잭션만 롤백되고, 결과는 좋아요한 상태로 같다.
			transactionTemplate.executeWithoutResult(status -> {
				// 탈퇴와 같은 회원 잠금을 잡아, 탈퇴가 끝난 회원의 좋아요가 다시 저장되지 않게 한다.
				// 저장이 먼저 끝나면 탈퇴가 이 행을 지우고, 탈퇴가 먼저 끝나면 여기서 거부한다.
				User user = userRepository.findByIdForUpdate(userId)
					.filter(found -> found.getDeletedAt() == null)
					.orElseThrow(() -> new AuthException(AuthErrorCode.USER_NOT_FOUND));
				designLikeRepository.save(DesignLike.builder()
					.user(user)
					.design(entityManager.getReference(Design.class, designId))
					.build());
			});
		} catch (DataIntegrityViolationException alreadyLiked) {
			// 이미 다른 요청이 좋아요를 저장했으므로 성공으로 처리한다.
		}
	}

	/** 좋아요를 취소한다. 좋아요하지 않은 디자인이어도 그대로 성공한다. */
	@Transactional
	public void unlike(Long userId, Long designId) {
		designLikeRepository.deleteByUserIdAndDesignId(userId, designId);
	}
}
