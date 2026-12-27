package nailroad.domain.design.service;

import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.DesignSearchResponse;
import nailroad.domain.design.dto.response.DesignFilterListResponse;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignFilter;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.enums.HashtagGroup;
import nailroad.domain.design.repository.DesignFilterRepository;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.DesignSearchRepository;
import nailroad.domain.design.repository.FilterOptionRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.*;

class DesignServiceTest {
    private final DesignRepository designs = mock(DesignRepository.class);
    private final DesignSearchRepository searchRepository = mock(DesignSearchRepository.class);
    private final DesignFilterRepository designFilters = mock(DesignFilterRepository.class);
    private final FilterOptionRepository options = mock(FilterOptionRepository.class);
    private final DesignLikeRepository likes = mock(DesignLikeRepository.class);
    private final CloudFrontImageUrlService images = mock(CloudFrontImageUrlService.class);
    private final DesignService service = new DesignService(designs, searchRepository, designFilters, likes, options, images,
            mock(UserRepository.class), mock(ShopRepository.class));

    private final FilterOption oneTone = option(1L, FilterType.STYLE, "ONE_TONE", "원톤", null, true, 1);
    private final FilterOption french = option(2L, FilterType.STYLE, "FRENCH", "프렌치", null, true, 2);
    private final FilterOption oval = option(3L, FilterType.SHAPE, "OVAL", "오벌", null, true, 1);
    private final FilterOption pink = option(4L, FilterType.COLOR, "PINK", "핑크", null, true, 1);
    private final FilterOption knit = option(5L, FilterType.HASHTAG, "KNIT_NAIL", "#니트네일", HashtagGroup.PATTERN, true, 2);
    private final FilterOption soft = option(6L, FilterType.HASHTAG, "SOFT_NAIL", "#여리여리네일", HashtagGroup.MOOD, true, 1);
    private final FilterOption cherry = option(7L, FilterType.HASHTAG, "CHERRY_BLOSSOM_NAIL", "#벚꽃네일", HashtagGroup.SEASON, false, 3);

    @Test
    void searchReturnsItemsWithFiltersAndFalseLiked() {
        Design design = design(20L, "화이트 프렌치");
        when(searchRepository.findMatchingIds(Long.MAX_VALUE, 21, "", List.of())).thenReturn(List.of(20L));
        when(searchRepository.countMatching("", List.of())).thenReturn(1L);
        when(designs.findByIdIn(List.of(20L))).thenReturn(List.of(design));
        List<DesignFilter> attachedFilters = List.of(
                attached(design, french), attached(design, pink), attached(design, oneTone),
                attached(design, oval), attached(design, knit), attached(design, cherry));
        when(designFilters.findByDesign_IdIn(List.of(20L))).thenReturn(attachedFilters);
        when(images.readUrl("designs/20.jpg")).thenReturn("https://images.example.com/designs/20.jpg");

        DesignSearchResponse result = service.search(null, null, null, null, null, null, null, "20");

        DesignSearchResponse.Item item = result.items().getFirst();
        assertEquals("https://images.example.com/designs/20.jpg", item.designImageUrl());
        assertEquals(1200, item.imageWidth());
        assertEquals(800, item.imageHeight());
        assertEquals(List.of(new FilterItem("ONE_TONE", "원톤"), new FilterItem("FRENCH", "프렌치")), item.styles());
        assertEquals(List.of(new FilterItem("OVAL", "오벌")), item.shapes());
        assertEquals(List.of(new FilterItem("PINK", "핑크")), item.colors());
        assertFalse(item.isLiked());
        assertFalse(result.hasNext());
        assertNull(result.nextCursor());
        assertEquals(1L, result.totalCount());
        verifyNoInteractions(options);
    }

    @Test
    void filterCodesAreTurnedIntoExposedOptionIdsPerType() {
        when(options.findByExposedTrueOrderByFilterTypeAscSortOrderAsc())
                .thenReturn(List.of(oneTone, french, oval, pink, knit, soft));
        List<Set<Long>> groups = List.of(Set.of(1L, 2L), Set.of(5L));
        when(searchRepository.findMatchingIds(91L, 2, "니트", groups)).thenReturn(List.of(80L, 70L));
        when(searchRepository.countMatching("니트", groups)).thenReturn(6L);
        Design first = design(80L, "봄 네일");
        when(designs.findByIdIn(List.of(80L))).thenReturn(List.of(first));
        when(designFilters.findByDesign_IdIn(List.of(80L))).thenReturn(List.of());

        DesignSearchResponse result = service.search(null, " 니트 ", List.of("ONE_TONE", " FRENCH", "ONE_TONE", ""),
                null, List.of(), List.of("KNIT_NAIL"), "91", "1");

        assertEquals(List.of(80L), result.items().stream().map(DesignSearchResponse.Item::designId).toList());
        assertEquals(List.of(), result.items().getFirst().styles());
        assertTrue(result.hasNext());
        assertEquals(80L, result.nextCursor());
        assertEquals(6L, result.totalCount());
    }

    @Test
    void unknownOrHiddenCodeIsInvalidFilter() {
        when(options.findByExposedTrueOrderByFilterTypeAscSortOrderAsc()).thenReturn(List.of(oneTone, knit));

        CustomException unknown = assertThrows(CustomException.class,
                () -> service.search(null, null, List.of("NOPE"), null, null, null, null, "20"));
        CustomException hidden = assertThrows(CustomException.class,
                () -> service.search(null, null, null, null, null, List.of("CHERRY_BLOSSOM_NAIL"), null, "20"));
        CustomException wrongType = assertThrows(CustomException.class,
                () -> service.search(null, null, null, null, null, List.of("ONE_TONE"), null, "20"));

        assertEquals(DesignErrorCode.INVALID_FILTER, unknown.getErrorCode());
        assertEquals(DesignErrorCode.INVALID_FILTER, hidden.getErrorCode());
        assertEquals(DesignErrorCode.INVALID_FILTER, wrongType.getErrorCode());
        verifyNoInteractions(searchRepository);
    }

    @Test
    void matchingIdsCanBeLoadedInDifferentOrder() {
        Design first = design(80L, "첫째");
        Design second = design(70L, "둘째");
        when(searchRepository.findMatchingIds(Long.MAX_VALUE, 21, "", List.of())).thenReturn(List.of(80L, 70L));
        when(designs.findByIdIn(List.of(80L, 70L))).thenReturn(List.of(second, first));
        when(designFilters.findByDesign_IdIn(anyCollection())).thenReturn(List.of());

        DesignSearchResponse result = service.search(null, null, null, null, null, null, null, "20");

        assertEquals(List.of(80L, 70L), result.items().stream().map(DesignSearchResponse.Item::designId).toList());
    }

    @Test
    void searchMarksDesignsLikedByLoggedInUser() {
        Design first = design(80L, "첫째");
        Design second = design(70L, "둘째");
        when(searchRepository.findMatchingIds(Long.MAX_VALUE, 21, "", List.of())).thenReturn(List.of(80L, 70L));
        when(designs.findByIdIn(List.of(80L, 70L))).thenReturn(List.of(first, second));
        when(designFilters.findByDesign_IdIn(anyCollection())).thenReturn(List.of());
        when(likes.findLikedDesignIds(7L, List.of(80L, 70L))).thenReturn(List.of(70L));

        DesignSearchResponse result = service.search(7L, null, null, null, null, null, null, "20");

        assertEquals(List.of(false, true),
                result.items().stream().map(DesignSearchResponse.Item::isLiked).toList());
    }

    @Test
    void anonymousSearchDoesNotLookUpLikes() {
        Design design = design(80L, "첫째");
        when(searchRepository.findMatchingIds(Long.MAX_VALUE, 21, "", List.of())).thenReturn(List.of(80L));
        when(designs.findByIdIn(List.of(80L))).thenReturn(List.of(design));
        when(designFilters.findByDesign_IdIn(anyCollection())).thenReturn(List.of());

        DesignSearchResponse result = service.search(null, null, null, null, null, null, null, "20");

        assertFalse(result.items().getFirst().isLiked());
        verifyNoInteractions(likes);
    }

    @Test
    void emptySearchDoesNotLoadDesigns() {
        when(searchRepository.findMatchingIds(Long.MAX_VALUE, 21, "", List.of())).thenReturn(List.of());

        DesignSearchResponse result = service.search(null, null, null, null, null, null, null, "20");

        assertTrue(result.items().isEmpty());
        verifyNoInteractions(designs, designFilters, likes, images);
    }

    @Test
    void filtersAreGroupedByTypeAndHashtagGroupInDisplayOrder() {
        FilterOption knitPattern = option(8L, FilterType.HASHTAG, "CHECK_NAIL", "#체크네일", HashtagGroup.PATTERN, true, 1);
        when(options.findByExposedTrueOrderByFilterTypeAscSortOrderAsc())
                .thenReturn(new ArrayList<>(List.of(pink, knit, french, oneTone, oval, knitPattern, soft)));

        DesignFilterListResponse result = service.getFilters();

        assertEquals(List.of(new FilterItem("ONE_TONE", "원톤"), new FilterItem("FRENCH", "프렌치")), result.styles());
        assertEquals(List.of(new FilterItem("OVAL", "오벌")), result.shapes());
        assertEquals(List.of(new FilterItem("PINK", "핑크")), result.colors());
        assertEquals(2, result.hashtagGroups().size());
        assertEquals("MOOD", result.hashtagGroups().get(0).group());
        assertEquals("분위기", result.hashtagGroups().get(0).label());
        assertEquals(List.of(new FilterItem("SOFT_NAIL", "#여리여리네일")), result.hashtagGroups().get(0).items());
        assertEquals("PATTERN", result.hashtagGroups().get(1).group());
        assertEquals(List.of(new FilterItem("CHECK_NAIL", "#체크네일"), new FilterItem("KNIT_NAIL", "#니트네일")),
                result.hashtagGroups().get(1).items());
    }

    private Design design(Long id, String name) {
        Design design = mock(Design.class);
        Shop shop = mock(Shop.class);
        when(design.getId()).thenReturn(id);
        when(design.getName()).thenReturn(name);
        when(design.getShop()).thenReturn(shop);
        when(shop.getId()).thenReturn(5L);
        when(design.getDesignImageUrl()).thenReturn("designs/" + id + ".jpg");
        when(design.getImageWidth()).thenReturn(1200);
        when(design.getImageHeight()).thenReturn(800);
        return design;
    }

    static FilterOption option(Long id, FilterType type, String code, String label, HashtagGroup group,
                               boolean exposed, int sortOrder) {
        FilterOption option = mock(FilterOption.class);
        when(option.getId()).thenReturn(id);
        when(option.getFilterType()).thenReturn(type);
        when(option.getCode()).thenReturn(code);
        when(option.getLabel()).thenReturn(label);
        when(option.getHashtagGroup()).thenReturn(group);
        when(option.isExposed()).thenReturn(exposed);
        when(option.getSortOrder()).thenReturn(sortOrder);
        return option;
    }

    static DesignFilter attached(Design design, FilterOption option) {
        DesignFilter designFilter = mock(DesignFilter.class);
        when(designFilter.getDesign()).thenReturn(design);
        when(designFilter.getFilterOption()).thenReturn(option);
        return designFilter;
    }
}
