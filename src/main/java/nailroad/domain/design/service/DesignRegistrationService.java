package nailroad.domain.design.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.request.DesignRegistrationRequest;
import nailroad.domain.design.dto.response.DesignRegistrationResponse;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignFilter;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterSource;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.integration.DesignClassifierClient;
import nailroad.domain.design.integration.DesignClassifierClient.DesignClassification;
import nailroad.domain.design.repository.DesignFilterRepository;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.FilterOptionRepository;
import nailroad.domain.image.enums.ImagePurpose;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * 사장님이나 관리자가 올린 디자인 이미지를 AI 분류 서버로 분류해 필터와 함께 저장한다.
 * 분류는 몇 초 걸리므로 트랜잭션 밖에서 기다리고, 결과가 오면 디자인과 필터를 한 트랜잭션으로 저장한다.
 * 분류에 실패하면 디자인을 저장하지 않아 필터가 하나도 없는 디자인이 생기지 않게 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DesignRegistrationService {

	private static final String UUID_FILE_NAME = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\\.[a-z]{3,4}";

	private final ShopRepository shopRepository;
	private final DesignRepository designRepository;
	private final DesignFilterRepository designFilterRepository;
	private final FilterOptionRepository filterOptionRepository;
	private final DesignClassifierClient classifierClient;
	private final CloudFrontImageUrlService imageUrlService;
	private final TransactionTemplate transactionTemplate;

	public DesignRegistrationResponse register(Long userId, Long shopId, DesignRegistrationRequest request) {
		return register(shopId, request, shop -> {
			if (!shop.getUser().getId().equals(userId)) {
				throw new CustomException(DesignErrorCode.NOT_SHOP_OWNER);
			}
		});
	}

	/** 관리자가 샵 대신 등록한다. 샵 소유자인지만 확인하지 않는다. */
	public DesignRegistrationResponse registerByAdmin(Long shopId, DesignRegistrationRequest request) {
		return register(shopId, request, shop -> { });
	}

	private DesignRegistrationResponse register(
		Long shopId, DesignRegistrationRequest request, Consumer<Shop> ownerCheck
	) {
		transactionTemplate.executeWithoutResult(
			status -> validateRegistrable(shopRepository.findByIdAndDeletedAtIsNull(shopId), ownerCheck));
		if (!isDesignImageKeyOf(shopId, request.imageKey())) {
			throw new CustomException(DesignErrorCode.INVALID_IMAGE_KEY);
		}

		DesignClassification classification = classifierClient.classify(request.imageKey(), request.name());

		return transactionTemplate.execute(status -> save(shopId, request, classification, ownerCheck));
	}

	private DesignRegistrationResponse save(
		Long shopId, DesignRegistrationRequest request, DesignClassification classification, Consumer<Shop> ownerCheck
	) {
		// 순서 변경과 같은 샵 잠금을 잡아, 새 디자인이 항상 맨 뒤 순서를 받게 한다.
		Shop shop = validateRegistrable(shopRepository.findByIdForUpdate(shopId), ownerCheck);
		Map<FilterType, List<FilterOption>> selected = resolve(classification);

		Design design = designRepository.save(Design.builder()
			.shop(shop)
			.name(StringUtils.hasText(request.name()) ? request.name() : null)
			.designImageUrl(request.imageKey())
			.imageWidth(request.imageWidth())
			.imageHeight(request.imageHeight())
			.sortOrder(designRepository.findMaxSortOrder(shopId) + 1)
			.build());
		designFilterRepository.saveAll(selected.values().stream()
			.flatMap(Collection::stream)
			.map(option -> DesignFilter.builder()
				.design(design)
				.filterOption(option)
				.source(FilterSource.AI)
				.build())
			.toList());

		return new DesignRegistrationResponse(
			design.getId(),
			shopId,
			design.getName(),
			imageUrlService.readUrl(design.getDesignImageUrl()),
			design.getImageWidth(),
			design.getImageHeight(),
			items(selected.get(FilterType.STYLE)),
			items(selected.get(FilterType.SHAPE)),
			items(selected.get(FilterType.COLOR)),
			items(selected.get(FilterType.HASHTAG))
		);
	}

	private static Shop validateRegistrable(Optional<Shop> found, Consumer<Shop> ownerCheck) {
		Shop shop = found.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
		ownerCheck.accept(shop);
		if (shop.getApprovalStatus() != ShopApprovalStatus.APPROVED) {
			throw new CustomException(DesignErrorCode.SHOP_NOT_APPROVED);
		}
		return shop;
	}

	/** 이 샵 경로(designs/{shopId})로 발급한 업로드 키인지 확인한다. */
	private static boolean isDesignImageKeyOf(Long shopId, String imageKey) {
		String prefix = ImagePurpose.DESIGN.getKeyPrefix() + "/" + shopId + "/";
		return Pattern.matches(Pattern.quote(prefix) + UUID_FILE_NAME, imageKey);
	}

	/** 분류 서버가 고른 코드를 노출 중인 필터 항목으로 바꾸고, 종류별 개수 규칙을 다시 확인한다. */
	private Map<FilterType, List<FilterOption>> resolve(DesignClassification classification) {
		Map<String, FilterOption> options = filterOptionRepository.findByExposedTrueOrderByFilterTypeAscSortOrderAsc()
			.stream()
			.collect(Collectors.toMap(option -> key(option.getFilterType(), option.getCode()), Function.identity()));

		Map<FilterType, List<FilterOption>> selected = Map.of(
			FilterType.STYLE, lookUp(options, FilterType.STYLE, classification.style()),
			FilterType.SHAPE, lookUp(options, FilterType.SHAPE, classification.shape()),
			FilterType.COLOR, lookUp(options, FilterType.COLOR, classification.color()),
			FilterType.HASHTAG, lookUp(options, FilterType.HASHTAG, classification.hashtag())
		);
		boolean valid = selected.values().stream().noneMatch(List::isEmpty)
			&& selected.get(FilterType.COLOR).size() == 1;
		if (!valid) {
			log.warn("AI 분류 결과가 규칙에 맞지 않습니다. (style={}, shape={}, color={}, hashtag={})",
				classification.style(), classification.shape(), classification.color(), classification.hashtag());
			throw new CustomException(DesignErrorCode.CLASSIFICATION_FAILED);
		}
		return selected;
	}

	private static List<FilterOption> lookUp(Map<String, FilterOption> options, FilterType type, List<String> codes) {
		if (codes == null) {
			return List.of();
		}
		List<String> distinct = codes.stream().distinct().toList();
		List<FilterOption> found = distinct.stream()
			.map(code -> options.get(key(type, code)))
			.toList();
		if (found.contains(null)) {
			log.warn("AI 분류 서버가 노출 중이 아닌 {} 코드를 골랐습니다. ({})", type, distinct);
			throw new CustomException(DesignErrorCode.CLASSIFICATION_FAILED);
		}
		return found;
	}

	private static String key(FilterType type, String code) {
		return type + ":" + code;
	}

	private static List<FilterItem> items(List<FilterOption> options) {
		return options.stream()
			.map(option -> new FilterItem(option.getCode(), option.getLabel()))
			.toList();
	}
}
