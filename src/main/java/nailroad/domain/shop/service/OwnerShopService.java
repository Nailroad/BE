package nailroad.domain.shop.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.dto.response.DesignerResponse;
import nailroad.domain.shop.dto.response.OwnerShopResponse;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.DesignerRepository;
import nailroad.domain.shop.repository.ShopPriceRepository;
import nailroad.domain.shop.repository.ShopRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 사장님 마이 화면에 보여줄 내 샵을 조회한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OwnerShopService {

	private final ShopRepository shopRepository;
	private final ShopPriceRepository shopPriceRepository;
	private final DesignRepository designRepository;
	private final DesignerRepository designerRepository;
	private final CloudFrontImageUrlService imageUrlService;

	/** 반려 후 다시 신청했으면 가장 최근에 신청한 샵을 보여준다. 등록한 샵이 없으면 null이다. */
	public OwnerShopResponse getMyShop(Long ownerId) {
		return shopRepository.findFirstByUser_IdAndDeletedAtIsNullOrderByIdDesc(ownerId)
			.map(this::toResponse)
			.orElse(null);
	}

	private OwnerShopResponse toResponse(Shop shop) {
		List<DesignerResponse> designers = designerRepository.findAllByShop_IdOrderByIdAsc(shop.getId()).stream()
			.map(DesignerResponse::from)
			.toList();
		List<OwnerShopResponse.Image> images = shop.getShopImage().stream()
			.map(imageKey -> new OwnerShopResponse.Image(imageKey, imageUrlService.readUrl(imageKey)))
			.toList();
		return new OwnerShopResponse(shop.getId(), shop.getShopName(), shop.getApprovalStatus(), shop.getRejectReason(),
			shop.getShopPhone(), shop.getShopOwnerPhone(), shop.getShopAddress(), shop.getDetailAddress(),
			shop.getBankName(), shop.getAccountNumber(), shop.getAccountHolder(), completedSteps(shop, designers),
			designers, images);
	}

	/** 기본 정보, 가격, 디자인, 디자이너 순서로 확인해, 처음 비어 있는 단계 앞까지의 수를 돌려준다. */
	private int completedSteps(Shop shop, List<DesignerResponse> designers) {
		if (shop.getBusinessHour().isEmpty()) {
			return 0;
		}
		if (!shopPriceRepository.existsByShop_Id(shop.getId())) {
			return 1;
		}
		if (!designRepository.existsByShop_IdAndDeletedAtIsNull(shop.getId())) {
			return 2;
		}
		return designers.isEmpty() ? 3 : 4;
	}
}
