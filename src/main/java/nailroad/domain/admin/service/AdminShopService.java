package nailroad.domain.admin.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.Detail;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.ListResponse;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** 관리자가 샵 입점 신청을 조회하고 승인하거나 반려한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminShopService {

	private final ShopRepository shopRepository;

	/** 승인 상태가 없으면 전체를, 있으면 그 상태의 신청만 최근 신청순으로 조회한다. */
	public ListResponse getList(ShopApprovalStatus approvalStatus) {
		List<Shop> shops = approvalStatus == null
			? shopRepository.findAllByOrderByIdDesc()
			: shopRepository.findAllByApprovalStatusOrderByIdDesc(approvalStatus);
		List<Item> items = shops.stream()
			.map(shop -> new Item(shop.getId(), shop.getShopName(), shop.getShopPhone(), shop.getShopAddress(),
				shop.getDetailAddress(), shop.getApprovalStatus()))
			.toList();
		return new ListResponse(items.size(), items);
	}

	public Detail getDetail(Long shopId) {
		Shop shop = shopRepository.findById(shopId)
			.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
		return new Detail(shop.getId(), shop.getShopName(), shop.getShopPhone(), shop.getShopOwnerPhone(),
			shop.getShopAddress(), shop.getDetailAddress(), shop.getBankName(), shop.getAccountNumber(),
			shop.getAccountHolder(), shop.getApprovalStatus(), shop.getRejectReason(), shop.getCreatedAt());
	}

	@Transactional
	public void approve(Long shopId) {
		findPending(shopId).approve();
	}

	/** 반려 사유는 선택이다. */
	@Transactional
	public void reject(Long shopId, String reason) {
		findPending(shopId).reject(StringUtils.hasText(reason) ? reason.strip() : null);
	}

	private Shop findPending(Long shopId) {
		Shop shop = shopRepository.findByIdForUpdate(shopId)
			.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
		if (shop.getApprovalStatus() != ShopApprovalStatus.PENDING) {
			throw new CustomException(ShopErrorCode.NOT_PENDING);
		}
		return shop;
	}
}
