package nailroad.domain.admin.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.request.DesignReviewRequest;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ReviewItem;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ReviewListResponse;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignFilter;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterSource;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.repository.DesignFilterRepository;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.FilterOptionRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminDesignService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final ShopRepository shopRepository;
	private final DesignRepository designRepository;
	private final DesignFilterRepository designFilterRepository;
	private final FilterOptionRepository filterOptionRepository;
	private final CloudFrontImageUrlService imageUrlService;

	public ListResponse getList(Long shopId) {
		if (!shopRepository.existsByIdAndDeletedAtIsNull(shopId)) {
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

	/** AI 검수 탭. 저장할 때 빠지지 않도록 노출이 꺼진 태그도 함께 보여준다. */
	public ReviewListResponse getReviewList(boolean reviewed, Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		Slice<Design> page = designRepository.findReviewPage(reviewed,
			Objects.requireNonNullElse(cursor, Long.MAX_VALUE), PageRequest.ofSize(pageSize));
		Map<Long, List<DesignFilter>> filters = designFilterRepository
			.findByDesign_IdIn(page.map(Design::getId).getContent()).stream()
			.collect(Collectors.groupingBy(filter -> filter.getDesign().getId()));
		List<ReviewItem> items = page.stream()
			.map(design -> toReviewItem(design, filters.getOrDefault(design.getId(), List.of())))
			.toList();
		return new ReviewListResponse(designRepository.countByReviewedAtIsNullAndDeletedAtIsNull(),
			designRepository.countByReviewedAtIsNotNullAndDeletedAtIsNull(), items, pageSize, page.hasNext(),
			page.hasNext() ? items.getLast().designId() : null);
	}

	/** 보낸 태그로 바꾸고 검수 완료로 처리한다. 그대로 둔 태그는 붙인 주체(AI, ADMIN)를 유지한다. */
	@Transactional
	public void review(Long designId, DesignReviewRequest request) {
		Long shopId = designRepository.findShopIdById(designId)
			.orElseThrow(() -> new CustomException(DesignErrorCode.DESIGN_NOT_FOUND));
		Design design = findForUpdate(shopId, designId);
		List<DesignFilter> current = designFilterRepository.findByDesign_IdIn(List.of(designId));
		Set<FilterOption> attached = current.stream().map(DesignFilter::getFilterOption).collect(Collectors.toSet());
		Set<FilterOption> selected = findOptions(request, attached);

		designFilterRepository.deleteAll(current.stream()
			.filter(filter -> !selected.contains(filter.getFilterOption()))
			.toList());
		designFilterRepository.saveAll(selected.stream()
			.filter(option -> !attached.contains(option))
			.map(option -> DesignFilter.builder().design(design).filterOption(option).source(FilterSource.ADMIN).build())
			.toList());
		design.completeReview(LocalDateTime.now(), current.stream()
			.filter(filter -> filter.getSource() == FilterSource.AI)
			.map(DesignFilter::getFilterOption)
			.map(option -> option.getFilterType() + ":" + option.getCode())
			.toList());
	}

	/** 요청한 코드를 필터 항목으로 바꾼다. 노출 중이거나 이미 붙어 있는 항목만 고를 수 있다. */
	private Set<FilterOption> findOptions(DesignReviewRequest request, Set<FilterOption> attached) {
		Set<FilterOption> selectable = new HashSet<>(attached);
		selectable.addAll(filterOptionRepository.findByExposedTrueOrderByFilterTypeAscSortOrderAsc());
		Set<FilterOption> selected = new HashSet<>();
		Map.of(FilterType.STYLE, request.styles(), FilterType.SHAPE, request.shapes(),
			FilterType.COLOR, request.colors(), FilterType.HASHTAG, request.hashtags()
		).forEach((type, codes) -> codes.forEach(code -> selected.add(selectable.stream()
			.filter(option -> option.getFilterType() == type && option.getCode().equals(code))
			.findFirst()
			.orElseThrow(() -> new CustomException(DesignErrorCode.INVALID_FILTER)))));
		return selected;
	}

	private ReviewItem toReviewItem(Design design, List<DesignFilter> filters) {
		return new ReviewItem(design.getId(), design.getShop().getShopName(),
			imageUrlService.readUrl(design.getDesignImageUrl()), design.getImageWidth(), design.getImageHeight(),
			toTags(filters, FilterType.STYLE), toTags(filters, FilterType.SHAPE),
			toTags(filters, FilterType.COLOR), toTags(filters, FilterType.HASHTAG));
	}

	private static List<FilterItem> toTags(List<DesignFilter> filters, FilterType type) {
		return filters.stream()
			.map(DesignFilter::getFilterOption)
			.filter(option -> option.getFilterType() == type)
			.sorted(Comparator.comparingInt(FilterOption::getSortOrder))
			.map(option -> new FilterItem(option.getCode(), option.getLabel()))
			.toList();
	}

	/** 사장님의 순서 변경, 삭제와 같은 샵 잠금을 잡아, 동시에 저장해도 서로의 변경을 덮어쓰지 않게 한다. */
	private Design findForUpdate(Long shopId, Long designId) {
		shopRepository.findByIdForUpdate(shopId)
			.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
		return designRepository.findByIdAndShop_IdAndDeletedAtIsNull(designId, shopId)
			.orElseThrow(() -> new CustomException(DesignErrorCode.DESIGN_NOT_FOUND));
	}
}
