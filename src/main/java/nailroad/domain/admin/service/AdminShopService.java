package nailroad.domain.admin.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.Detail;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.ListResponse;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.DesignRepository.ShopDesignCount;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.service.NotificationService;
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
	private final DesignRepository designRepository;
	private final NotificationService notificationService;

	/** 승인 상태가 없으면 전체를, 있으면 그 상태의 신청만 최근 신청순으로 조회한다. */
	public ListResponse getList(ShopApprovalStatus approvalStatus) {
		List<Shop> shops = approvalStatus == null
			? shopRepository.findAllByDeletedAtIsNullOrderByIdDesc()
			: shopRepository.findAllByApprovalStatusAndDeletedAtIsNullOrderByIdDesc(approvalStatus);
		Map<Long, Long> designCounts = designRepository.countByShop().stream()
			.collect(Collectors.toMap(ShopDesignCount::getShopId, ShopDesignCount::getDesignCount));
		List<Item> items = shops.stream()
			.map(shop -> new Item(shop.getId(), shop.getShopName(), shop.getShopPhone(), shop.getShopAddress(),
				shop.getDetailAddress(), shop.getApprovalStatus(), designCounts.getOrDefault(shop.getId(), 0L)))
			.toList();
		return new ListResponse(items.size(), items);
	}

	public Detail getDetail(Long shopId) {
		Shop shop = shopRepository.findByIdAndDeletedAtIsNull(shopId)
			.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
		return new Detail(shop.getId(), shop.getShopName(), shop.getShopPhone(), shop.getShopOwnerPhone(),
			shop.getShopAddress(), shop.getDetailAddress(), shop.getBankName(), shop.getAccountNumber(),
			shop.getAccountHolder(), shop.getApprovalStatus(), shop.getRejectReason(), shop.getCreatedAt());
	}

	/** 승인하고 사장님에게 알린다. */
	@Transactional
	public void approve(Long shopId) {
		Shop shop = findPending(shopId);
		shop.approve();
		notifyOwner(shop, NotificationType.SHOP_APPROVED, "샵 승인이 완료됐어요", "샵 정보를 등록하고 고객을 만나보세요");
	}

	/** 반려하고 사장님에게 알린다. 반려 사유는 선택이다. */
	@Transactional
	public void reject(Long shopId, String reason) {
		Shop shop = findPending(shopId);
		shop.reject(StringUtils.hasText(reason) ? reason.strip() : null);
		notifyOwner(shop, NotificationType.SHOP_REJECTED, "샵 승인이 반려됐어요", "반려 사유를 확인하고 다시 신청해 주세요");
	}

	private void notifyOwner(Shop shop, NotificationType type, String title, String body) {
		notificationService.notify(shop.getUser().getId(), type, title, body, shop.getId());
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
