package nailroad.domain.shop.service;

import lombok.RequiredArgsConstructor;
import nailroad.domain.shop.dto.response.OwnerShopResponse;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 사장님 마이 화면에 보여줄 내 샵을 조회한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OwnerShopService {

	private final ShopRepository shopRepository;

	/** 반려 후 다시 신청했으면 가장 최근에 신청한 샵을 보여준다. 등록한 샵이 없으면 null이다. */
	public OwnerShopResponse getMyShop(Long ownerId) {
		return shopRepository.findFirstByUser_IdOrderByIdDesc(ownerId).map(this::toResponse).orElse(null);
	}

	private OwnerShopResponse toResponse(Shop shop) {
		return new OwnerShopResponse(shop.getId(), shop.getShopName(), shop.getApprovalStatus(), shop.getRejectReason(),
			shop.getShopPhone(), shop.getShopOwnerPhone(), shop.getShopAddress(), shop.getDetailAddress(),
			shop.getBankName(), shop.getAccountNumber(), shop.getAccountHolder());
	}

}
