package nailroad.domain.design.service;

import lombok.RequiredArgsConstructor;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.DesignDetailResponse;
import nailroad.domain.design.dto.DesignRecommendationResponse;
import nailroad.domain.design.dto.DesignSearchResponse;
import nailroad.domain.design.dto.response.DesignFilterListResponse;
import nailroad.domain.design.dto.response.DesignFilterListResponse.HashtagGroupItem;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignFilter;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.enums.HashtagGroup;
import nailroad.domain.design.repository.DesignFilterRepository;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.DesignRepository.RecommendationRow;
import nailroad.domain.design.repository.DesignSearchRepository;
import nailroad.domain.design.repository.FilterOptionRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DesignService {
    private static final Comparator<FilterOption> DISPLAY_ORDER =
            Comparator.comparing(FilterOption::getFilterType).thenComparingInt(FilterOption::getSortOrder);

    private final DesignRepository designRepository;
    private final DesignSearchRepository designSearchRepository;
    private final DesignFilterRepository designFilterRepository;
    private final DesignLikeRepository designLikeRepository;
    private final FilterOptionRepository filterOptionRepository;
    private final CloudFrontImageUrlService imageUrlService;
    private final UserRepository userRepository;
    private final ShopRepository shopRepository;

    /** 검색 필터 화면에 보여줄 항목. 노출이 꺼진 항목(지난 시즌 해시태그 등)은 빠진다. */
    @Transactional(readOnly = true)
    public DesignFilterListResponse getFilters() {
        Map<FilterType, List<FilterOption>> byType = new EnumMap<>(FilterType.class);
        filterOptionRepository.findByExposedTrueOrderByFilterTypeAscSortOrderAsc().stream()
                .sorted(DISPLAY_ORDER)
                .forEach(option -> byType.computeIfAbsent(option.getFilterType(), type -> new ArrayList<>())
                        .add(option));

        Map<HashtagGroup, List<FilterItem>> byGroup = new EnumMap<>(HashtagGroup.class);
        for (FilterOption hashtag : byType.getOrDefault(FilterType.HASHTAG, List.of())) {
            if (hashtag.getHashtagGroup() != null) {
                byGroup.computeIfAbsent(hashtag.getHashtagGroup(), group -> new ArrayList<>()).add(item(hashtag));
            }
        }
        List<HashtagGroupItem> hashtagGroups = byGroup.entrySet().stream()
                .map(entry -> new HashtagGroupItem(entry.getKey().name(), entry.getKey().getLabel(), entry.getValue()))
                .toList();

        return new DesignFilterListResponse(
                items(byType.get(FilterType.STYLE)),
                items(byType.get(FilterType.SHAPE)),
                items(byType.get(FilterType.COLOR)),
                hashtagGroups
        );
    }

    /** 좋아요 수와 좋아요 여부가 서로 맞도록 같은 스냅샷(REPEATABLE READ)에서 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DesignDetailResponse getDetail(Long userId, Long designId) {
        if (designId == null || designId < 1) {
            throw new CustomException(DesignErrorCode.INVALID_DESIGN_ID);
        }

        Design design = designRepository.findByIdAndVisibleTrueAndDeletedAtIsNull(designId)
                .orElseThrow(() -> new CustomException(DesignErrorCode.DESIGN_NOT_FOUND));
        Map<FilterType, List<FilterItem>> filters = filtersByDesign(List.of(designId))
                .getOrDefault(designId, Map.of());
        return new DesignDetailResponse(
                design.getId(),
                design.getShop().getId(),
                design.getShop().getShopName(),
                design.getShop().getShopAddress(),
                design.getName(),
                imageUrlService.readUrl(design.getDesignImageUrl()),
                design.getImageWidth(),
                design.getImageHeight(),
                filters.getOrDefault(FilterType.STYLE, List.of()),
                filters.getOrDefault(FilterType.SHAPE, List.of()),
                filters.getOrDefault(FilterType.COLOR, List.of()),
                filters.getOrDefault(FilterType.HASHTAG, List.of()),
                designLikeRepository.countByDesign_Id(designId),
                likedDesignIds(userId, List.of(designId)).contains(designId)
        );
    }

    @Transactional(readOnly = true)
    public DesignSearchResponse search(Long userId, String keyword, List<String> style, List<String> shape,
                                       List<String> color, List<String> hashtag,
                                       String cursor, String size) {
        int pageSize = parseSize(size);
        long searchCursor = parseCursor(cursor);
        List<Set<Long>> optionIdGroups = parseFilters(Map.of(
                FilterType.STYLE, codes(style),
                FilterType.SHAPE, codes(shape),
                FilterType.COLOR, codes(color),
                FilterType.HASHTAG, codes(hashtag)));
        String search = keyword == null ? "" : keyword.trim().toUpperCase(Locale.ROOT);

        List<Long> matchingIds = designSearchRepository.findMatchingIds(
                searchCursor, pageSize + 1, search, optionIdGroups);
        boolean hasNext = matchingIds.size() > pageSize;
        List<Long> pageIds = matchingIds.subList(0, Math.min(pageSize, matchingIds.size()));
        Long nextCursor = hasNext ? pageIds.getLast() : null;
        long totalCount = designSearchRepository.countMatching(search, optionIdGroups);
        return new DesignSearchResponse(getItems(userId, pageIds), pageSize, hasNext, nextCursor, totalCount);
    }

    /** 회원의 취향 해시태그와 겹치는 디자인을 추천한다. 로그인하지 않았거나 취향이 없으면 빈 목록이다. */
    @Transactional(readOnly = true)
    public DesignRecommendationResponse getRecommendations(Long userId, String cursor, String size) {
        int pageSize = parseSize(size);
        RecommendationCursor after = parseRecommendationCursor(cursor);
        List<String> hashtagCodes = userId == null ? null
                : userRepository.findById(userId).map(User::getPreferredTagNames).orElse(null);
        if (hashtagCodes == null) {
            return new DesignRecommendationResponse(List.of(), pageSize, false, null);
        }

        Slice<RecommendationRow> rows = designRepository.findRecommendations(
                hashtagCodes, after.matchCount(), after.designId(), PageRequest.ofSize(pageSize));
        RecommendationRow last = rows.hasNext() ? rows.getContent().getLast() : null;
        String nextCursor = last == null ? null : last.getMatchCount() + "-" + last.getDesignId();
        List<Long> designIds = rows.map(RecommendationRow::getDesignId).getContent();
        return new DesignRecommendationResponse(getItems(userId, designIds), pageSize, rows.hasNext(), nextCursor);
    }

    /** 고객이 샵 상세에서 볼 디자인을 사장님이 정한 순서대로 모두 조회한다. 공개되지 않은 샵은 없는 샵으로 본다. */
    @Transactional(readOnly = true)
    public List<DesignSearchResponse.Item> getShopDesigns(Long userId, Long shopId) {
        shopRepository.findPublicShop(shopId).orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
        return getItems(userId, designRepository.findVisibleIdsByShopId(shopId));
    }

    /** 디자인 목록에 보여줄 항목을 받은 ID 순서대로 만든다. 검색, 맞춤형 네일 추천, 샵 디자인 목록이 함께 쓴다. */
    private List<DesignSearchResponse.Item> getItems(Long userId, List<Long> designIds) {
        if (designIds.isEmpty()) {
            return List.of();
        }
        Map<Long, Design> designsById = new HashMap<>();
        designRepository.findByIdIn(designIds).forEach(design -> designsById.put(design.getId(), design));
        Map<Long, Map<FilterType, List<FilterItem>>> filters = filtersByDesign(designIds);
        Set<Long> likedIds = likedDesignIds(userId, designIds);
        List<DesignSearchResponse.Item> items = new ArrayList<>();
        for (Long id : designIds) {
            Design design = designsById.get(id);
            Map<FilterType, List<FilterItem>> designFilters = filters.getOrDefault(id, Map.of());
            items.add(new DesignSearchResponse.Item(
                    design.getId(), design.getShop().getId(), design.getName(),
                    imageUrlService.readUrl(design.getDesignImageUrl()),
                    design.getImageWidth(), design.getImageHeight(),
                    designFilters.getOrDefault(FilterType.STYLE, List.of()),
                    designFilters.getOrDefault(FilterType.SHAPE, List.of()),
                    designFilters.getOrDefault(FilterType.COLOR, List.of()),
                    likedIds.contains(id)));
        }
        return items;
    }

    /** 로그인한 회원이 좋아요한 디자인 ID. 로그인하지 않았으면 비어 있다. */
    private Set<Long> likedDesignIds(Long userId, List<Long> designIds) {
        if (userId == null || designIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(designLikeRepository.findLikedDesignIds(userId, designIds));
    }

    /** 디자인별로 붙은 항목을 종류별·정렬 순서대로 모은다. 노출이 꺼진 항목은 보여주지 않는다. */
    private Map<Long, Map<FilterType, List<FilterItem>>> filtersByDesign(Collection<Long> designIds) {
        Map<Long, Map<FilterType, List<FilterItem>>> result = new HashMap<>();
        designFilterRepository.findByDesign_IdIn(designIds).stream()
                .filter(designFilter -> designFilter.getFilterOption().isExposed())
                .sorted(Comparator.comparing(DesignFilter::getFilterOption, DISPLAY_ORDER))
                .forEach(designFilter -> {
                    FilterOption option = designFilter.getFilterOption();
                    result.computeIfAbsent(designFilter.getDesign().getId(), id -> new EnumMap<>(FilterType.class))
                            .computeIfAbsent(option.getFilterType(), type -> new ArrayList<>())
                            .add(item(option));
                });
        return result;
    }

    /** 요청한 코드를 노출 중인 항목 ID로 바꾼다. 없거나 노출이 꺼진 코드는 잘못된 필터로 본다. */
    private List<Set<Long>> parseFilters(Map<FilterType, Set<String>> codesByType) {
        if (codesByType.values().stream().allMatch(Set::isEmpty)) {
            return List.of();
        }
        Map<FilterType, Map<String, Long>> exposed = new EnumMap<>(FilterType.class);
        for (FilterOption option : filterOptionRepository.findByExposedTrueOrderByFilterTypeAscSortOrderAsc()) {
            exposed.computeIfAbsent(option.getFilterType(), type -> new HashMap<>())
                    .put(option.getCode(), option.getId());
        }

        List<Set<Long>> groups = new ArrayList<>();
        for (FilterType type : FilterType.values()) {
            Set<String> codes = codesByType.get(type);
            if (codes.isEmpty()) {
                continue;
            }
            Map<String, Long> idsByCode = exposed.getOrDefault(type, Map.of());
            Set<Long> ids = new HashSet<>();
            for (String code : codes) {
                Long id = idsByCode.get(code);
                if (id == null) {
                    throw new CustomException(DesignErrorCode.INVALID_FILTER);
                }
                ids.add(id);
            }
            groups.add(ids);
        }
        return groups;
    }

    private static Set<String> codes(List<String> values) {
        if (values == null) {
            return Set.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static List<FilterItem> items(List<FilterOption> options) {
        if (options == null) {
            return List.of();
        }
        return options.stream().map(DesignService::item).toList();
    }

    private static FilterItem item(FilterOption option) {
        return new FilterItem(option.getCode(), option.getLabel());
    }

    private long parseCursor(String cursor) {
        if (cursor == null) {
            return Long.MAX_VALUE;
        }
        try {
            long value = Long.parseLong(cursor);
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException ignored) {
        }
        throw new CustomException(DesignErrorCode.INVALID_CURSOR);
    }

    /** "{겹친 개수}-{디자인 ID}" 형식의 추천 커서를 읽는다. 첫 페이지는 모든 디자인보다 앞인 최댓값이다. */
    private RecommendationCursor parseRecommendationCursor(String cursor) {
        if (cursor == null) {
            return new RecommendationCursor(Integer.MAX_VALUE, Long.MAX_VALUE);
        }
        if (!cursor.matches("[1-9]\\d{0,8}-[1-9]\\d{0,17}")) {
            throw new CustomException(DesignErrorCode.INVALID_CURSOR);
        }
        String[] parts = cursor.split("-");
        return new RecommendationCursor(Integer.parseInt(parts[0]), Long.parseLong(parts[1]));
    }

    private record RecommendationCursor(int matchCount, long designId) {
    }

    private int parseSize(String size) {
        try {
            int value = Integer.parseInt(size);
            if (value >= 1 && value <= 50) {
                return value;
            }
        } catch (NumberFormatException ignored) {
        }
        throw new CustomException(DesignErrorCode.INVALID_PAGE_SIZE);
    }
}
