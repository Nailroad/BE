package nailroad.domain.admin.service;

import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ListResponse;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminDesignService {

	private final ShopRepository shopRepository;
	private final DesignRepository designRepository;
	private final CloudFrontImageUrlService imageUrlService;

	public ListResponse getList(Long shopId) {
		if (!shopRepository.existsById(shopId)) {
			throw new CustomException(ShopErrorCode.NOT_FOUND);
		}
		List<Item> items = designRepository.findByShop_IdAndDeletedAtIsNullOrderBySortOrderAscIdAsc(shopId).stream()
			.map(design -> new Item(design.getId(), design.getName(),
				imageUrlService.readUrl(design.getDesignImageUrl()), design.getImageWidth(), design.getImageHeight(),
				design.isVisible()))
			.toList();
		return new ListResponse(items.size(), items);
	}

	@Transactional
	public void changeVisibility(Long shopId, Long designId, boolean visible) {
		findForUpdate(shopId, designId).changeVisibility(visible);
	}

	@Transactional
	public void delete(Long shopId, Long designId) {
		findForUpdate(shopId, designId).delete(LocalDateTime.now());
	}

	/** 사장님의 순서 변경, 삭제와 같은 샵 잠금을 잡아, 동시에 저장해도 서로의 변경을 덮어쓰지 않게 한다. */
	private Design findForUpdate(Long shopId, Long designId) {
		shopRepository.findByIdForUpdate(shopId)
			.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
		return designRepository.findByIdAndShop_IdAndDeletedAtIsNull(designId, shopId)
			.orElseThrow(() -> new CustomException(DesignErrorCode.DESIGN_NOT_FOUND));
	}
}
