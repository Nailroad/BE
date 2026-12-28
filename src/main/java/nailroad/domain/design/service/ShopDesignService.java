package nailroad.domain.design.service;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.response.ShopDesignResponse;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 사장님이 본인 샵에 등록한 디자인을 관리한다. 삭제와 순서 변경은 샵을 잠가 한 번에 하나씩 처리한다. */
@Service
@RequiredArgsConstructor
public class ShopDesignService {

	private final ShopRepository shopRepository;
	private final DesignRepository designRepository;
	private final CloudFrontImageUrlService imageUrlService;

	@Transactional(readOnly = true)
	public List<ShopDesignResponse> getDesigns(Long userId, Long shopId) {
		validateOwner(shopRepository.findByIdAndDeletedAtIsNull(shopId), userId);
		return findDesigns(shopId).stream()
			.map(design -> new ShopDesignResponse(design.getId(), design.getName(),
				imageUrlService.readUrl(design.getDesignImageUrl()), design.getImageWidth(), design.getImageHeight()))
			.toList();
	}

	/** 견적과 매거진이 참조하는 디자인일 수 있어 행을 지우지 않고 삭제 시각만 남긴다. */
	@Transactional
	public void delete(Long userId, Long shopId, Long designId) {
		validateOwner(shopRepository.findByIdForUpdate(shopId), userId);
		designRepository.findByIdAndShop_IdAndDeletedAtIsNull(designId, shopId)
			.orElseThrow(() -> new CustomException(DesignErrorCode.DESIGN_NOT_FOUND))
			.delete(LocalDateTime.now());
	}

	/** 화면과 서버의 디자인 목록이 다르면(다른 기기에서 등록·삭제한 경우 등) 순서를 바꾸지 않고 거부한다. */
	@Transactional
	public void changeOrder(Long userId, Long shopId, List<Long> designIds) {
		validateOwner(shopRepository.findByIdForUpdate(shopId), userId);
		Map<Long, Design> designs = findDesigns(shopId).stream()
			.collect(Collectors.toMap(Design::getId, Function.identity()));
		if (designIds.size() != designs.size() || !designs.keySet().equals(new HashSet<>(designIds))) {
			throw new CustomException(DesignErrorCode.INVALID_ORDER);
		}
		for (int index = 0; index < designIds.size(); index++) {
			designs.get(designIds.get(index)).changeSortOrder(index + 1);
		}
	}

	private List<Design> findDesigns(Long shopId) {
		return designRepository.findByShop_IdAndDeletedAtIsNullOrderBySortOrderAscIdAsc(shopId);
	}

	private static void validateOwner(Optional<Shop> found, Long userId) {
		Shop shop = found.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
		if (!shop.getUser().getId().equals(userId)) {
			throw new CustomException(DesignErrorCode.NOT_SHOP_OWNER);
		}
	}
}
