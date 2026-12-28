package nailroad.domain.shop.service;

import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.event.repository.EventRepository;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 사장님이나 관리자가 샵을 삭제한다. 심사 상태와 관계없이 삭제할 수 있다. */
@Service
@RequiredArgsConstructor
@Transactional
public class ShopDeletionService {

	private final ShopRepository shopRepository;
	private final DesignRepository designRepository;
	private final EstimateResponseRepository estimateResponseRepository;
	private final ReservationRepository reservationRepository;
	private final EventRepository eventRepository;
	private final Clock clock;

	public void delete(Long userId, Long shopId) {
		Shop shop = find(shopId);
		if (!shop.getUser().getId().equals(userId)) {
			throw new CustomException(ShopErrorCode.NOT_OWNER);
		}
		delete(shop);
	}

	/** 관리자가 삭제한다. 샵 소유자인지만 확인하지 않는다. */
	public void deleteByAdmin(Long shopId) {
		delete(find(shopId));
	}

	private void delete(Shop shop) {
		if (reservationRepository.existsByEstimateSchedule_EstimateResponse_Shop_IdAndStatusIn(shop.getId(),
			ReservationStatus.ACTIVE_STATUSES)) {
			throw new CustomException(ShopErrorCode.ACTIVE_RESERVATION_EXISTS);
		}
		LocalDateTime now = LocalDateTime.now(clock);
		shop.delete(now);
		designRepository.deleteAllByShopId(shop.getId(), now);
		estimateResponseRepository.closeActiveByShopId(shop.getId(), now);
		eventRepository.unlinkShop(shop.getId());
	}

	private Shop find(Long shopId) {
		return shopRepository.findByIdForUpdate(shopId)
			.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
	}
}
